# AI Agent 回滚实战：旧版还能跑 7 分钟，为什么一个会话也切不回去？

发布后第 38 分钟，退款 Agent 的 v2 开始把分账金额算错。值班同学看了眼发布单，v1 定在第 45 分钟关闭，镜像还在，健康检查也是绿的。现在把流量拨回去，来得及吗？

在这次演练里，**第 37 分钟还有一个会话能救，第 38 分钟就只剩下修新版这条路了。** 更棘手的是，哪怕把故障提前到第 10 分钟，7 个会话里也只有 3 个可以直接切回去。

[上一篇](https://blog.csdn.net/qwe86314/article/details/173151136)讲了旧工具版本什么时候可以关。这一篇反过来算，从计划关闭的时间往前倒推，最晚什么时候必须做决定。用 Spring Boot 写决策逻辑，Spring Cloud Gateway 转发请求，Vue 3 和 React 18 各做一套能拖动时间轴的演练台。

[GitHub 完整源码 · day17-rollback](https://github.com/zhoubiao188/ai-agent-lab/tree/main/day17-rollback)

## 一、先拿一笔 299 元的退款试试

用户说“刚才那笔 299 元的订单帮我退了”。v2 已经生成业务单号 R-731，调用退款工具，等了 3 秒，超时。这时滚回 v1，把最后一条用户消息重新喂给模型。

v1 看见什么？一条退款请求。它看不到 v2 记在新字段里的 R-731。假如 v1 又生成 R-732，支付通道按退款单号幂等，两次请求的键不同。即使通道还有累计退款上限，系统也多了一笔需要解释的写入尝试。

所以值班时先做两个动作。

1. 暂停有问题工具的新派单，保留查单和接收回调的能力。把新会话导向已经验证过的处理路径。
2. 拿存量会话的业务单号、执行代次和通道回执逐笔判断。R-731 先查原单，拿到确定结果前，禁止重新发起退款。

下面 7 条是固定测试数据，每条都能在 `Rollback.CASES` 找到。演练从模型已经决定调用工具的那一刻开始，离线运行，不接真实支付通道。

| 会话 | v2 留下了什么 | 第 10 分钟的动作 |
| --- | --- | --- |
| A | 仅读取订单，快照和转换器都能用到第 60 分钟前 | SWITCH |
| B | 没有写入，快照第 30 分钟失效 | SWITCH |
| C | 没有写入，金额转换器第 26 分钟下线 | SWITCH |
| D | 新增分账明细，v1 只能表达一个总额 | KEEP_V2 |
| E | 已拿到派单资格，请求在途 | RECONCILE |
| F | 通道响应超时，结果未知 | RECONCILE |
| G | 退款成功，v1 读不到回执 | KEEP_V2 |

D 和 G 都保留新版状态，处理方式却不同。D 要等能理解分账明细的处理器接管。G 可以直接返回原回执，避免再执行一次工具。这里的 KEEP_V2 允许暂停，绝不能让已知有故障的代码继续算钱。

## 二、为什么第 18 分钟就要算上重新开放的成本

把发布时刻记作第 0 分钟。演练里有三个运维动作，时间都可以在代码里调整。

- 第 20 分钟封口（SEALED）。旧版只收尾，恢复准入、预热并校验要额外预算 5 分钟。
- 第 45 分钟关闭（CLOSED）。只留一条指示旧版本已退役的记录，也就是墓碑。演练策略禁止直接激活这个版本。
- 第 90 分钟清理墓碑（PURGED）。此后只走向前修复。重新部署旧代码也要按一次新发布处理。

每笔会话切换本身预算 2 分钟。假设计划封口和关闭的任务照常执行，不能临时把它们取消。快照、字段转换器、旧版准入三者只要有一个先失效，就没法按原计划完成回切。

```java
int deadline = Math.min(CLOSE_AT,
        Math.min(session.snapshotUntil(), session.adapterUntil()));
boolean reopen = stage == Stage.SEALED
        || (stage == Stage.OPEN && minute + 2 >= 20);
int finishAt = minute + 2 + (reopen ? 5 : 0);
```

先过副作用和数据兼容性检查，再比较 `finishAt < deadline`。截止时刻按失效处理。这里的 2 分钟、5 分钟是演练参数，线上应换成自己演练得到的耗时预算，另外留出排队和时钟误差。

注意第 18 分钟。现在接口还开着，但切换做完恰好赶上第 20 分钟封口。只检查 `stage == SEALED` 会少算 5 分钟。代码把跨过封口的情况也算进去，按第 25 分钟完成做保守估计。

拿 C 算一遍。第 18 分钟启动，18 + 2 + 5 = 25，转换器在第 26 分钟失效，还有余量。第 19 分钟启动，19 + 2 + 5 = 26，触碰截止点，C 出局。只看网关状态，两次看到的都是 OPEN。

## 三、把时间轴拖一遍

下面是启动两个 jar 后，经过网关请求 `/api/preview?minute=…` 得到的结果。候选数包含需要先恢复准入的会话。每一行都是独立快照，上一行的操作不会改变下一行。

| 决策时刻（分钟） | 旧版状态 | 可直接尝试 | 需先恢复准入 | 候选总数 |
| --- | --- | --- | --- | --- |
| 10、17 | OPEN | A、B、C | 无 | 3 |
| 18 | OPEN | 无 | A、B、C | 3 |
| 19 | OPEN | 无 | A、B | 2 |
| 20、22 | SEALED | 无 | A、B | 2 |
| 23、37 | SEALED | 无 | A | 1 |
| 38 | SEALED | 无 | 无 | 0 |
| 45 | CLOSED | 无 | 无 | 0 |
| 90 | PURGED | 无 | 无 | 0 |

B 的截止点是 30，最晚整数启动时刻是 30 − 7 − 1 = 22。A 的快照能保留到第 60 分钟，旧版却在第 45 分钟就关闭，所以最晚是 45 − 7 − 1 = 37。这里减 1 来自整分钟采样，换成连续时间就写成 t < 38。

如果把旧版关闭时间延到 60，能救回谁？第 38 分钟启动，预计第 45 分钟完成，A 会重新进入候选。B 的快照早已失效，C 的转换器也已下线。这时继续延长镜像保留期对 B、C 都没有帮助。

## 四、预览通过后，退款线程抢先了一步

第 10 分钟，A 通过了预览。恰好用户又发来一句“确认退款”，派单线程和回切线程都读到了 `v2 / epoch 7 / NONE`。两个线程都检查一次“当前没有在途请求”，再各自更新状态，检查就会失效。

在 `Handoff.java` 里，两条路径竞争同一个不可变快照。派单先登记 IN_FLIGHT，抢到资格才允许往外发。下面省略了前置检查，保留两条路径各自的提交点。

```java
// 回切线程
return current.compareAndSet(seen,
        new State(seen.epoch() + 1, "v1", Effect.NONE));

// 派单线程（另一个方法）
return current.compareAndSet(seen,
        new State(seen.epoch() + 1, "v2", Effect.IN_FLIGHT));
```

`AtomicReference` 在这里比较对象引用。两个线程拿的是同一个 seen，获胜者写入全新的 State。失败者必须重新读状态，不能沿用刚才的决策。

| 先提交的操作 | switched | dispatched | 最终状态 |
| --- | --- | --- | --- |
| 回切 | true | false | v1 / 8 / NONE |
| 派单 | false | true | v2 / 8 / IN_FLIGHT |

接口里的 dispatched 只表示取得了派单资格。网页固定回放这两种顺序，方便逐步观察。单元测试另外用 `CyclicBarrier` 让两个线程同时起跑，跑了 1,000 轮，每轮都断言只有一方成功、epoch 只加一次、版本和副作用状态与胜者一致。

### 换成多实例，条件应该写在哪里

把同一个 JVM 里的 CAS 搬到数据库，两个动作都要竞争同一行。下面是回切一侧的 SQL 示意，假设 deadline_at 已按同一发布计划物化，且计划变更会同步更新受影响行的 revision。

```sql
UPDATE agent_session
SET tool_version = 'v1', epoch = epoch + 1, revision = revision + 1
WHERE session_id = :id
  AND tool_version = 'v2'
  AND epoch = :epoch AND revision = :revision
  AND effect = 'NONE' AND v1_readable = TRUE
  AND admission = 'OPEN'
  AND :estimated_finish < deadline_at
  AND CURRENT_TIMESTAMP < deadline_at;
```

派单侧也校验同一版 epoch、revision 和 NONE，更新为 IN_FLIGHT，并在同一事务写入带原业务单号的 outbox 记录。影响行数为 0 就重新读取。外部调用由事务提交后的消费者处理，重试沿用业务单号。

还要处理一个容易漏掉的故障点：通道收到了请求，消费者在写回执前崩了。此刻数据库仍然是 IN_FLIGHT。恢复时先按业务单号查单，不能因为本地没有成功记录就换号重发。若通道既不支持查单也没有可靠幂等保证，就把这一笔转人工核对。

数据库和 outbox 是生产落地示意。仓库里的 Java 实现只验证单进程状态竞争，没有模拟数据库隔离级别、真实支付或时钟漂移。

## 五、在本地复现

准备 JDK 17+、Maven 3.9 和 Node.js 22。进入下面的目录后，分别在两个终端启动服务。

```bash
git clone --depth 1 https://github.com/zhoubiao188/ai-agent-lab.git
cd ai-agent-lab/day17-rollback
mvn clean verify
java -jar agent-service/target/agent-service-1.0.0.jar
```

```bash
# 另一个终端，工作目录同上
java -jar gateway/target/gateway-1.0.0.jar
```

不用前端也可以对照上面两张表。

```bash
curl -s 'http://127.0.0.1:18080/api/preview?minute=37'
curl -s 'http://127.0.0.1:18080/api/preview?minute=38'
curl -s 'http://127.0.0.1:18080/api/replay?first=DISPATCH'
```

前两次看 eligible 从 1 变成 0，第三次看 switched 为 false。想拖时间轴，在同一项目目录再开一个终端运行下列命令。React 版把 web-vue 换成 web-react 即可。

```bash
cd web-vue
npm ci
npm run dev
```

Vue 默认端口 5173，React 默认端口 5174。两边共用 `shared/api.ts`，都通过 Vite 代理访问网关。快速拖动时，Vue 在 watch 清理回调中取消旧请求，React 在 useEffect 清理函数中取消。否则第 37 分钟的慢响应可能覆盖第 38 分钟的结果，界面会把最后一个候选“变回来”。

本次运行的 18 个测试全部通过，两个前端均通过类型检查和构建。可以试着只改一行：把 `finishAt >= deadline` 改成 `finishAt > deadline`，再跑 `mvn test`。第 19、23、38 分钟这三组断言会把边界错误暴露出来。

回到那笔 299 元的退款。值班面板里最值得放在一起的三个字段，是原业务单号 R-731、通道结果 UNKNOWN 和下一步 RECONCILE。即使 v1 还能再跑一整天，这笔钱也得先查清楚。

[完整项目、测试和两套前端源码](https://github.com/zhoubiao188/ai-agent-lab/tree/main/day17-rollback)
