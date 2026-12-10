# Day 09 · 幂等不在 if 里:唯一索引、状态机 CAS 和「这次是不是我做的」

Day08 讲"做了之后坏了怎么收场"。这一篇往上一层:**同一件事,怎么保证只发生一次。**

起点是一个所有团队都写过的版本 —— Redis `hasKey` 判重。它上线一年零故障,然后某天日志里出现两条同订单号的 `CHARGE` 流水,时间差 43 毫秒。

原因不是 Redis。是那两个请求的幂等键**不一样**:前端每次重试都重新 `randomUUID()`。

## 这一篇做四件事

1. **把原子性交还给数据库**:抢占是一条 `INSERT`,判重在主键里,不是在你的 `if` 里。
2. **`Claim` 分四种不是两种**:Granted / Replayed / InFlight / Mismatch。少一种就多一类静默错误。
3. **状态机挡住唯一索引挡不住的那一半**:幂等键防"同一个请求",`WHERE status=?` 防"同一个意图"。
4. **副作用按 `applied` 触发,不按 200 触发**:12 个请求都成功,只有 1 个该给用户发短信。

## 三道防线,对应三个约束

```
idem_record.idem_key  PRIMARY KEY          → 同一个请求
orders.status         WHERE status = ?     → 同一次跃迁
ledger(order_id, entry) UNIQUE INDEX       → 同一笔钱
```

第三道是唯一一条"前面全烂了也兜得住"的。前两道防请求,这一道防钱。

## 实测:7200 次并发调用

60 单 × 12 线程 × 3 剧本 × 5 配置。

| 配置 | S1 账本 | S1 通知 | S2 账本 | S2 通知 | S3 账本 | S3 通知 | S3 错乱 |
|---|---|---|---|---|---|---|---|
| A0 裸执行 | 1.00 | 11.88 | 1.00 | 12.00 | 1.00 | 12.00 | 60 |
| A1 内存判重 | 1.00 | 6.60 | 1.00 | 10.18 | 1.00 | 9.95 | 60 |
| A2 唯一索引 | 1.00 | 1.00 | 1.00 | 12.00 | 1.00 | 11.92 | 60 |
| A3 唯一索引+结果 | 1.00 | 1.00 | 1.00 | 12.00 | 1.00 | 12.00 | 60 |
| A4 全量防线 | 1.00 | 1.00 | 1.00 | 1.00 | 0.00 | 0.00 | 0 |

三个最值得看的数字:

- **账本一列五档全是 1.00。** 唯一索引单独就保住了钱。它比业务代码里十层判断都管用。
- **S2 里 A3 和 A0 完全一样。** 唯一索引 + 结果持久化,对"不同键同一意图"一文不值。这是整篇最反直觉的一格。
- **S3 只有 A4 是 0。** A0~A3 把 60 张已取消订单全改成了已支付,一笔钱都没少扣 —— 而且不报错。

剧本:

| 剧本 | 12 个线程在干什么 |
|---|---|
| S1 同键重复 | 拿同一个幂等键,同时打进来 |
| S2 异键同意图 | 拿 12 个不同键,都想把同一单推到 PAID |
| S3 已取消订单 | 去付 60 张已经 CANCELLED 的废单 |

## 六个真会踩的坑

1. **幂等键不能由网关生成** —— 补出来的键每次重试都是新的,等于把幂等层关掉,而且关得悄无声息。
2. **同样不能由 LLM 生成** —— 模型会很认真地编 UUID,每次规划编一个新的。键由执行框架生成,绑定 step。
3. **唯一索引和软删除会打架** —— 软删除后主键还占着,`SELECT` 又查不到,结果是永久 409。
4. **MySQL 唯一索引对 NULL 宽容** —— 参与唯一索引的列一律 `NOT NULL`,否则物理防重直接失效。
5. **失败记录不能一刀切** —— 4xx 释放键(允许改参数重试),5xx 保留键(不许重复),写反了后果相反。
6. **`IN_PROGRESS` 需要回收** —— 进程被 kill 后记录卡住,所有重试都会等到超时。定时扫描,P99 × 3~5。

## 怎么跑

```bash
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar &
java -jar gateway/target/gateway-1.0.0.jar &

mvn -pl idem-core test        # 9 个用例,约 6 秒

cd web-vue   && npm install && npm run dev   # 5173
cd web-react && npm install && npm run dev   # 5174
```

前端选一个配置,点「同时打进去」,看账本行数、通知条数和订单最终状态。从 A0 换到 A4,同一个剧本,三个数字全部变成 1。

## 工程结构

```
idem-core/        与框架无关的幂等内核(跑在 H2 上)
  db/             Db、Schema、Tx
  idem/           Claim、Claims、JdbcIdemStore、MemoryIdemStore
  order/          OrderStatus、OrderRepository(只有 advance)、ChargeService
  ledger/         LedgerRepository(唯一索引)
  notify/         NotifyService(故意没有唯一索引)
  engine/         ExecutorMode、IdempotentExecutor
  bench/          IdemBench(3 剧本 × 5 配置)
agent-service/    Spring Boot 3,8081
gateway/          Spring Cloud Gateway,8080(缺键直接 400)
web-vue/          Vue 3 + TS,5173
web-react/        React 18 + TS,5174
```

`OrderRepository` 里没有 `setStatus`,只有 `advance(from, to)`。这是刻意的:一旦提供无条件 setter,就一定有人会在某个分支里调用它,状态机随即形同虚设。

## 文章

[幂等不是 if 判断,是数据库的约束](https://blog.csdn.net/qwe86314/article/details/172166879)

## 系列

- Day 01 从零手写 AI Agent(SSE + Function Calling)
- Day 02 Redis 会话记忆 + 滚动摘要压缩
- Day 03 RAG 检索工程化(BM25 / 向量 / RRF / 重排 + 评测集)
- Day 04 工具调用可靠性(参数自纠正 / 分类重试 / 并行 / 熔断)
- Day 05 多 Agent 协作(计划契约 / 静态校验 / 意图覆盖 / Critic)
- Day 06 可观测与成本(决策台账 / 六信号嫌疑排序 / 尾部采样)
- Day 07 高风险工具闸门(风险分级 / 挂起审批 / 哈希链审计)
- Day 08 写操作一致性(逆序补偿 / 不可逆边界 / 对账自愈)
- Day 09 数据库层幂等(唯一索引 / 状态机 CAS / applied)
