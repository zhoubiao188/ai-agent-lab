# 幂等不是 if 判断,是数据库的约束:唯一索引、状态机 CAS 和「这次是不是我做的」

去年双十一前,我们把支付接口的幂等重写了一遍。原来的版本在 Redis 里做判重,`hasKey` 没有就跑,跑完再 `set`。上线一年,零故障。

今年三月,有人在日志里搜到一句话:同一个订单号,两条 `CHARGE` 流水,金额都是 299,时间差 43 毫秒。

翻回去看那两个请求。第一个是用户点的,第二个是前端 30 秒超时之后自动重试的。两个请求的幂等键**不一样** —— 因为前端每次重试都重新 `crypto.randomUUID()`。

这次不是 Redis 的锅。是我们从来没认真回答过一个问题:**幂等键到底保护了什么。**

Day08 讲的是"做了之后坏了怎么收场"。这一篇往上一层,讲更基础的一件事:**同一件事,怎么保证只发生一次。**

代码在 [zhoubiao188/ai-agent-lab · day09-db-idempotency](https://github.com/zhoubiao188/ai-agent-lab/tree/main/day09-db-idempotency),9 个用例全绿,其中一个是 60 单 × 12 线程 × 3 剧本 × 5 配置 = 7200 次并发调用的评测,双前端能跑。

---

## 一、先看一个所有人都写过的幂等

```java
public String charge(String key, String orderId) {
    String cached = redis.get("idem:" + key);
    if (cached != null) {
        return cached;                      // ① 判过了,直接返回
    }
    String result = doCharge(orderId);      // ② 干活,可能几百毫秒
    redis.set("idem:" + key, result, 24h);  // ③ 记下来
    return result;
}
```

这段代码看着很对。它的问题不在任何一行,在于①和③之间有一条缝。

12 个请求同时到达,12 个线程在①处都读到 `null`,12 个都往下走,12 个都执行 `doCharge`。

Redis 的 `SETNX` 能堵住这条缝,`SET key value NX` 是原子的。但只堵住一半:

**1、** 多实例部署时,如果用的是本地 `ConcurrentHashMap`,两个 Pod 各有一份,天生互不可见,连缝都不用找。

**2、** 就算用 `SETNX` 抢到了,`doCharge` 执行到一半进程被 kill,键还在 Redis 里,值是"进行中",24 小时后过期,这 24 小时里所有重试都会拿到一个空洞的"进行中"。

**3、** Redis 主从切换,写主库的键没同步到从库,键消失,下一次重试重新执行一遍。

三条加起来,结论是:**你要的原子性,Redis 只在很窄的条件下给得起。**

而数据库每天都在这件事上给你保证:主键冲突检测是原子的,`UPDATE ... WHERE` 的"读-判断-写"是在同一把行锁里完成的。这些不是特性,是数据库存在的理由。

---

## 二、把约束写进 schema

第一步不是写代码,是改表。

```sql
CREATE TABLE idem_record (
  idem_key      VARCHAR(96)  PRIMARY KEY,   -- 第一道:同一个键只可能有一条
  request_hash  VARCHAR(64)  NOT NULL,
  state         VARCHAR(16)  NOT NULL,      -- IN_PROGRESS / COMPLETED / FAILED
  response_code INT,
  response_body CLOB,
  created_at    TIMESTAMP    NOT NULL,
  updated_at    TIMESTAMP    NOT NULL
);

CREATE TABLE ledger (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_id  VARCHAR(32)   NOT NULL,
  entry     VARCHAR(16)   NOT NULL,         -- CHARGE / REFUND
  amount    DECIMAL(12,2) NOT NULL,
  created_at TIMESTAMP    NOT NULL
);

CREATE UNIQUE INDEX uk_ledger_order_entry ON ledger(order_id, entry);
```

三张表,三个约束,对应三道防线。它们防的不是同一件事:

**1、** `idem_record` 的主键防的是**同一个请求**重复到达。

**2、** `orders.status` 的条件更新防的是**同一次状态跃迁**重复生效 —— 哪怕幂等键不同。

**3、** `ledger` 的唯一索引防的是**同一笔钱**被记两次 —— 哪怕前两道全写错了。

第三道是唯一一条"即使前面烂透了也仍然兜得住"的。前两道防请求,这一道防钱。

这里有个顺序上的反直觉:**最外层可以糙,因为内层是硬的。** 幂等记录留一条 `IN_PROGRESS` 没收尾,不影响正确性,因为账本只有一个 CHARGE 的位置。反过来就不行:如果幂等记录做得很完美,账本却随便插,那键一过期就完蛋。

所以下面的代码里,幂等记录的写入用的是**独立短事务**(插入即提交),不和业务绑在一起。业务可能跑几百毫秒,把一行记录和它锁在同一个长事务里,等于让这条链路串行。

---

## 三、四种结果,不是两种

`tryClaim` 返回"抢到了/没抢到"是不合格的。至少四种:

| 结果 | 含义 | 该怎么办 |
|---|---|---|
| Granted | 你是第一个 | 执行业务 |
| Replayed | 别人做完了 | 返回他存下的响应体 |
| InFlight | 别人正在做 | 等一下,或者让客户端带同一个键重试 |
| Mismatch | 同键不同体 | 报错,这是客户端 bug |

Mismatch 最容易被忽略,也最贵。用户第一次提交 299,拿到超时,改成 199 拿同一个键重试,你返回了缓存的 299 —— 用户看到"成功",实际扣的是 299。静默返回旧结果在这里不是幂等,是欺骗。

```java
public sealed interface Claim {
    record Granted(String key) implements Claim {}
    record Replayed(int code, String body) implements Claim {}
    record InFlight(long ageMillis) implements Claim {}
    record Mismatch(String storedHash) implements Claim {}
}
```

抢键的实现只有一条 INSERT:

```java
public Claim tryClaim(String key, String requestHash) {
    for (int attempt = 0; attempt < 3; attempt++) {
        try {
            insertInProgress(key, requestHash);   // INSERT,冲突就抛 23505
            return new Claim.Granted(key);
        } catch (SQLException e) {
            if (!isUniqueViolation(e)) {
                throw new DbException("写幂等记录失败 " + key, e);
            }
        }
        IdemRecord record = load(key);
        if (record == null) {
            continue;                             // 冲突后又回滚了,再抢一次
        }
        return Claims.classify(record, requestHash, persistResult);
    }
    throw new DbException("幂等键反复抢占失败 " + key);
}
```

`isUniqueViolation` 判的是 SQLState `23505`(H2 / PostgreSQL)或错误码 `1062`(MySQL)。这个数字要在整个团队里统一,不然某个人写成 `catch (Exception e) { /* 忽略 */ }`,整套就废了。

---

## 四、InFlight 不能直接回 409

我第一版是这么写的:撞上 InFlight 就返回 409,让客户端重试。

跑完评测,数字很难看:12 个并发请求,1 个 200,11 个 409。

技术上没错 —— 确实有一个在跑。但用户看到的是 11 次"操作失败"。接下来会发生什么?用户点 11 次重试,每次带新键(如果他们像我们前端那样),于是 11 次都真的执行了。

正确的做法是等一下。业务只跑几毫秒,等 500 毫秒就能拿到结果:

```java
default Claim tryClaimAndWait(String key, String requestHash, long waitMillis) {
    Claim claim = tryClaim(key, requestHash);
    if (!(claim instanceof Claim.InFlight)) {
        return claim;
    }
    long deadline = System.currentTimeMillis() + waitMillis;
    while (System.currentTimeMillis() < deadline) {
        sleep(1);
        IdemRecord record = peek(key);
        if (record == null) {
            return tryClaim(key, requestHash);
        }
        if (record.state() != IdemState.IN_PROGRESS) {
            return Claims.classify(record, requestHash, persistResult());
        }
    }
    return claim;   // 还在跑,老实说
}
```

改完之后 A3 配置在 S1 剧本下从 1 个 200 加 11 个 409,变成 12 个 200,其中 11 个是重放。

等待上限不能大。等 5 秒,连接池就是停车场;等 500 毫秒,绝大多数业务够用,不够的那部分老实返回"还在跑"。

---

## 五、只挡住重复是不够的,还要给出同一个答案

`idem_record` 里有 `response_body` 这一列,很多人省掉。省掉之后语义就变了:从"给你和第一次一样的答案",变成"告诉你又成功了一次"。

评测里 A2 和 A3 的差别全在这一列:

| 配置 | 账本/单 | 通知/单 | 成功 | 拒绝 |
|---|---|---|---|---|
| A2 唯一索引,不存结果 | 1.00 | 1.00 | 60 | 660 |
| A3 唯一索引 + 结果持久化 | 1.00 | 1.00 | 720 | 0 |

A2 也没重复扣钱,账是对的。但 720 个请求里 660 个拿到 409,前端的处理逻辑是"失败了,弹个 toast",用户又点了一次。

**账对,体验错** —— 这是最容易被判为"已经修好了"的一类问题,因为它不进任何监控。

---

## 六、状态机:唯一索引挡不住的那一半

到这里,A3 看起来已经完整了。跑 S2 剧本,数字原形毕露:

12 个线程,12 个**不同**的幂等键,都想把同一张订单推到 PAID。A3 的通知条数是 12.00 —— 和 A0 裸执行一模一样。

原因不复杂:键确实不一样,请求确实是新的,`tryClaim` 每次都诚实地返回 Granted。幂等键保护的是"同一个请求",而这个剧本里根本没有同一个请求。

这是 Agent 场景的日常:

**1、** Planner 重规划了一次,生成了新的 step,新 step 携带新的幂等键。

**2、** 网关重试时换了连接,客户端库重新生成了键。

**3、** 订单详情页和收银台都能付款,两个入口各发各的键。

**4、** 审批通过后重新执行,人和系统各发了一次。

这时候能救你的只有业务自己:状态的跃迁必须是条件更新。

```java
public boolean advance(Connection c, String id, OrderStatus from, OrderStatus to) {
    try (PreparedStatement ps = c.prepareStatement(
            "UPDATE orders SET status=?, version=version+1, updated_at=? "
                    + "WHERE id=? AND status=?")) {
        ps.setString(1, to.name());
        ps.setTimestamp(2, new Timestamp(System.currentTimeMillis()));
        ps.setString(3, id);
        ps.setString(4, from.name());
        return ps.executeUpdate() == 1;      // affected = 0 就是"不是我干的"
    }
}
```

为什么不能"先 SELECT 判断,再 UPDATE"?因为判断发生在锁外面。两个线程可以同时读到 CREATED,然后同时写 PAID。把判断写进 `WHERE`,判断和写就在同一把锁里 —— 这是数据库给你省下的那段代码。

`affected = 0` 有两种含义,必须分开:

**1、** 已经改过了(重复请求)—— 返回成功。

**2、** 根本不该改(跳步)—— 报错。

```java
public boolean alreadyAtOrBeyond(OrderStatus target) {
    if (this == target) return true;
    return switch (target) {
        case PAID -> this == SHIPPED || this == REFUNDING || this == REFUNDED;
        case SHIPPED -> this == REFUNDING || this == REFUNDED;
        case REFUNDING -> this == REFUNDED;
        default -> false;
    };
}
```

不区分这两种,你的监控里就永远有一堆"幂等命中",而其中一部分其实是 bug。

---

## 七、真正的问题:「这次是不是我做的」

S3 剧本把最后一层皮揭了:60 张**已经取消**的订单,12 个线程去付。

| 配置 | 账本/单 | 通知/单 | 错乱 | 成功 | 拒绝 |
|---|---|---|---|---|---|
| A0 裸执行 | 1.00 | 12.00 | 60 | 720 | 0 |
| A1 内存判重 | 1.00 | 10.28 | 60 | 720 | 0 |
| A2 唯一索引 | 1.00 | 12.00 | 60 | 720 | 0 |
| A3 唯一索引+结果 | 1.00 | 12.00 | 60 | 720 | 0 |
| A4 全量防线 | 0.00 | 0.00 | 0 | 0 | 720 |

A0 到 A3 四档,全部把 60 张废单改成了已支付,全部给这些客户发了"支付成功"通知,全部记了一笔 CHARGE。唯一索引没拦住 —— 因为对每张订单来说,这是**第一笔** CHARGE,不重复。

这四档的代码长这样:

```java
orders.overwrite(c, orderId, OrderStatus.PAID);   // 没有 WHERE status=?
```

`overwrite` 永远返回成功。所以它永远看起来没错。这是"没有状态机"的全部代价,也是它最难被发现的原因:**它不报错。**

而 A4 用的是 `advance`,在 `WHERE` 里说了"从哪来",废单的跃迁直接 `affected = 0`,业务抛 409,一笔钱都没动。

顺带说一件更隐蔽的事。A0 到 A3 那 12 条通知是怎么发出去的?

```java
IdemOutcome outcome = executor.charge(...);
if (outcome.ok()) {
    notifier.paymentSucceeded(orderId);   // 200 就发
}
```

按"响应成功"触发副作用,12 个请求全 200,就发 12 条。这 12 条里只有 1 条对应真实发生的付款。**短信是真的花了钱的,而且数据库里没有任何唯一索引能拦住它** —— 一条"支付成功"短信和另一条长得一模一样,数据库凭什么判断重复?

所以副作用必须按"**这次是不是我做的**"触发,而不是"这次成功了"。这个信息只能来自条件更新:

```java
public record WorkResult(Map<String, Object> body, boolean applied) {}
```

条件更新返回 1,`applied = true`;返回 0,`applied = false`。上层只认这一个字段:

```java
if (result.applied()) {
    notifier.paymentSucceeded(orderId);
}
```

这就是为什么我在第五节说 A3 还不够。A3 的重放能省掉"重复执行",但省不掉"重复副作用" —— 因为不同键的重放根本不会发生。

---

## 八、15 组评测

60 单 × 12 线程 × 3 剧本 × 5 配置,共 7200 次调用。三张表。

主表(S1 同键重复):

| 配置 | 账本/单 | 通知/单 | 成功 | 拒绝 |
|---|---|---|---|---|
| A0 裸执行 | 1.00 | 11.88 | 720 | 0 |
| A1 内存判重 | 1.00 | 6.60 | 720 | 0 |
| A2 唯一索引 | 1.00 | 1.00 | 60 | 660 |
| A3 唯一索引+结果 | 1.00 | 1.00 | 720 | 0 |
| A4 全量防线 | 1.00 | 1.00 | 720 | 0 |

四个数字值得单独说:

**1、** **账本一列五档全是 1.00。** 唯一索引单独就保住了钱。这是本篇最不性感但最重要的一句:在账本上加一个唯一索引,比在业务代码里加十层判断都管用。

**2、** **A0 的 11.88 不是 12,是 12。** 差额是 H2 的调度抖动,复跑三次在 11.78 到 11.97 之间。它想表达的是"几乎每个请求都发了通知"。

**3、** **A1 的 6.60 是个讽刺。** 内存判重不但没解决问题,还把效果打了对折 —— 一半的请求在 `put` 之前被另一个线程抢先写入了,读到了 IN_PROGRESS。看起来比 A0 好,其实只是运气分布不同。

**4、** **A2 的 60/660 是我们线上真实发生过的形状。** 账对,但 92% 的请求看到失败。

S2 异键同意图:

| 配置 | 账本/单 | 通知/单 |
|---|---|---|
| A0 | 1.00 | 12.00 |
| A1 | 1.00 | 10.18 |
| A2 | 1.00 | 12.00 |
| A3 | 1.00 | 12.00 |
| A4 | 1.00 | 1.00 |

这一栏里,A3 和 A0 完全一样。**唯一索引 + 结果持久化,在这个剧本里一文不值。** 这是整篇最反直觉的一格。

S3 已取消订单那栏已经在第七节列过了,不再重复。

---

## 九、六个真会踩的坑

**1、幂等键不能由网关生成。**

```java
// 错的
String key = headers.getFirst("X-Idempotency-Key");
if (key == null) {
    key = UUID.randomUUID().toString();     // 顺手补一个
    headers.set("X-Idempotency-Key", key);
}
```

补出来的键每次重试都不一样,服务端看到的是永远全新的请求。这是把幂等层整个关掉,而且关得悄无声息 —— 代码还在,日志里还有键,监控显示"幂等命中率 0.3%"。

正确做法:没有键就 400,让调用方为"这一次业务意图"生成键,并在整个重试链路里复用。

**2、同样,幂等键不能由 LLM 生成。**

Agent 调工具的时候,如果让模型自己填 `idempotencyKey` 参数,它会很认真地编一个 UUID,而且每次规划都编一个新的。键必须由**执行框架**在"决定执行这一步"的时候生成,并和这一步的 `stepId` 绑定,重试时复用。

Day05 里我把幂等键写成 `taskId:stepId:hash(args)`,就是为了这个 —— 重规划后如果 args 变了,键应该变;args 没变,键必须不变。

**3、唯一索引和软删除会打架。**

```sql
-- 想删掉幂等记录做清理
UPDATE idem_record SET deleted = 1 WHERE created_at < NOW() - INTERVAL 7 DAY;
```

软删除之后,主键还占着,同一个键再进来还是冲突,但 `SELECT` 又查不到(因为带了 `deleted = 0`)。结果是永久性 409。

要么物理删除,要么把 `deleted` 拼进唯一索引。没有第三种。

**4、MySQL 的唯一索引对 NULL 是宽容的。**

`UNIQUE KEY (order_id, entry)` 里如果 `entry` 允许 NULL,那么可以插入任意多条 `(O1, NULL)`。这在 MySQL 里是标准行为,不是 bug,但会让你的"物理防重"直接失效。所有参与唯一索引的列,一律 `NOT NULL`。

**5、失败记录不能删。**

业务拒绝(4xx)要**释放**键 —— 事情没做,用户改完参数应该能用同一个键重试。

系统故障(5xx)要**保留**键 —— 你并不知道下游到底做没做,放掉就等于允许重复。

这两行写反的后果完全相反:都删,一个超时的请求会被重放成第二次扣款;都留,用户改完参数永远重试不了,只能等 24 小时 TTL。

**6、`IN_PROGRESS` 需要回收。**

进程被 kill,记录停在 IN_PROGRESS,所有重试都会等到超时然后返回 409,直到人工介入。

定时任务扫一遍超过 N 分钟还在 IN_PROGRESS 的记录,改成 FAILED 或者直接删掉。N 取业务 P99 耗时的三到五倍。这个任务不写,迟早有一天会在凌晨三点被叫起来。

---

## 十、这套东西放到 Agent 上

前面所有结论都成立,但 Agent 带来两个新变量。

**第一个是"意图"和"调用"的距离变远了。**

一次人类请求 = 一次工具调用,这是传统系统。Agent 里一次人类请求 = 一个计划 = N 次工具调用,中间还可能重规划。幂等键绑在"工具调用"上就太细了 —— 重规划会换键;绑在"人类请求"上又太粗 —— 不同步骤本来就应该各做各的。

绑在 **step** 上是对的,而且 step 的标识要稳定:内容 hash 而不是序号。

**第二个是副作用的种类变多了,而且大多没有唯一约束。**

给用户发消息、往群里推卡片、写飞书文档、提交工单 —— 这些东西在数据库里都没有天然的唯一样式。第五节那个"账本唯一索引"救不了它们,只有 `applied` 能救。

这也是为什么我把 `applied` 单独做成一个字段,而不是让上层去 `body.contains("CHARGED")`。字符串匹配会在某次重构之后静默失效,而 `applied` 不会 —— 它是编译器看得见的东西。

---

## 十一、结论

回到开头那两笔 299。

如果重写一遍,顺序是这样的:

**1、** 先加 `ledger(order_id, entry)` 唯一索引。这一步不写一行业务代码,单独就能把"重复扣款"的可能性降到零。先做这个。

**2、** 再加幂等记录表,主键是键,并且存 `response_body`。这一步解决的是"重试拿到不同答案"。

**3、** 再加状态机的条件更新。这一步解决的是"不同键,同一个意图"。

**4、** 最后把副作用挂到 `applied` 上。这一步解决的是"账对了,但用户收到 12 条短信"。

四步之间没有依赖,可以分开上线,也可以分开回滚。这一点很重要 —— 幂等不是一次重构,是四次小的、可验证的加固。

一个可以直接拿去用的判断标准:**如果你的幂等实现里出现了 `if (存在) return; ... 写入;`,那它不是幂等,是乐观的猜测。**

真正的幂等只有两种写法:让数据库替你判(唯一索引),或者让条件替你判(`WHERE status = ?`)。前者管"同一个请求",后者管"同一个意图"。两个都要。

下一篇写**幂等键的生命周期** —— 什么时候生成、存哪儿、什么时候能删,以及为什么"24 小时 TTL"这个数字几乎总是错的。

代码:[zhoubiao188/ai-agent-lab · day09-db-idempotency](https://github.com/zhoubiao188/ai-agent-lab/tree/main/day09-db-idempotency)

---

## 附:怎么跑起来

```bash
# 后端(8081)+ 网关(8080)
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar &
java -jar gateway/target/gateway-1.0.0.jar &

# 评测:9 个用例,约 6 秒
mvn -pl idem-core test

# 前端
cd web-vue && npm install && npm run dev      # 5173
cd web-react && npm install && npm run dev    # 5174
```

打开页面,选一个配置,点"同时打进去",看账本行数、通知条数和订单最终状态。把配置从 A0 换到 A4,同一个剧本,三个数字会全部变成 1。

---

## 附:工程结构

```
day09-db-idempotency/
├── idem-core/                    与框架无关的幂等内核(跑在 H2 上)
│   ├── db/       Db、Schema、Tx   建表、事务模板
│   ├── idem/     Claim、Claims、JdbcIdemStore、MemoryIdemStore
│   ├── order/    OrderStatus、OrderRepository(只有 advance)、ChargeService
│   ├── ledger/   LedgerRepository(唯一索引)
│   ├── notify/   NotifyService(故意没有唯一索引)
│   ├── engine/   ExecutorMode、IdempotentExecutor
│   └── bench/    IdemBench(3 剧本 × 5 配置)
├── agent-service/                Spring Boot 3,8081
├── gateway/                      Spring Cloud Gateway,8080(缺键直接 400)
├── web-vue/                      Vue 3 + TS,5173
└── web-react/                    React 18 + TS,5174
```

`OrderRepository` 里没有 `setStatus`,只有 `advance(from, to)`。这是刻意的:一旦提供无条件 setter,就一定有人会在某个分支里调用它,状态机随即形同虚设。
