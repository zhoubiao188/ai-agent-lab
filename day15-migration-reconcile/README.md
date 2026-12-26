# Day 15 · 跨版本迁移的状态对账

摘要带得走"说过什么",带不走"做到一半的工具调用"。

> 配套文章:https://blog.csdn.net/qwe86314/article/details/REPLACE_ARTICLE_ID

## 模块

```
reconcile-core         核心库(无 Spring 依赖)
  domain/              Drift(六类契约漂移)/ Outcome / Scenario(七类在途场景)/ Strategy(C0~C4)
  provider/            ProviderLedger(支付通道账本:全局幂等键 + 按单号回查)
  handoff/             PendingOp / HandoffManifest(交班单 + sha256 摘要)/ HandoffRegistry(epoch 栅栏)
  engine/              ReconcileEngine(迁移对账执行器)/ QueryPolicy(查询超时五策略)
  bench/               MigrationBench(四张表)/ DrainSim(排水先行)/ DriftBench(漂移对照)
agent-service          8081,四张表 + 交互回放(/api/replay)包成 REST
gateway                8080,迁移闸门过滤器:409 交班单 / X-Handoff-Id / epoch 认领 与 409 fenced
web-vue                Vue 3 控制台:四张表 + 交互回放
web-react              React 18 同一套界面的另一版实现
```

## 跑

```bash
mvn -o -pl reconcile-core test                          # 31 个用例:11 引擎 + 8 登记表 + 4 交班单 + 4 账本 + 4 报表
mvn -o -pl reconcile-core test -Dtest=ReportTest        # 只打四张表
mvn -o -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar  # :8081
java -jar gateway/target/gateway-1.0.0.jar              # :8080
cd web-vue   && npm i && npm run dev                    # :5173
cd web-react && npm i && npm run dev                    # :5174
```

## 四张表

| 实验 | 问题 | 结论 |
| --- | --- | --- |
| 表 1 五档配置 × 七类在途场景 | 摘要之外还要带什么、查什么、挡什么 | 2,100 次迁移,C0 14.3% → C1 42.9% → C2 57.1% → C3 85.7% → C4 100% |
| 表 2 对账查询超时 | 账本查不到/超时了怎么办 | q=15% 时 P0 重复 15 次、P1 丢单 30 次、P2 挂起 68 次;P3 重查 2 次后 0;P4 同键兜底全 0 |
| 表 3 排水先行 | 先等排空还是带着在途搬家 | 不等:交班单 54.3%;等 60s:5.5%,p95 只多 60 秒;没上限:max 6 小时 |
| 表 4 契约漂移 | 五种漂移 × 三种处理 | 无处理全错;适配器只救得了前四类;同名同参语义翻转连 schema 指纹都看不见 |

## 关键实现

- **交班单三样东西**:在途操作(原始幂等键 + 参数 + 契约指纹)、资源水线(这一轮检查点以来碰过的业务单号)、契约指纹;整张单算 sha256,认领时校验,改一个字段就露馅。
- **幂等键是通道级的**:v1 与 v2 调同一个支付通道,键空间共用 → 带原始键重放是安全的;真正缺的是"先查账再决定放不放"。
- **资源水线补台账丢失**:台账记录丢了(S4),拿业务单号回查支付通道,还能把"其实已经扣过"捞回来。
- **三类漂移处理**:单位换算(分→元,带整除校验)走适配器;已下线工具走遗留排空通道(按 v1 契约快照执行);同名同参语义翻转只能靠语义版本号 + 回归用例。
- **epoch 栅栏**:同一份移交给出的恢复权只认一个 owner;第二个恢复者拿同一个 epoch 来认领 → 409 `fenced`(回滚期残留实例、移交消息重投都被挡在这里)。
- **老接口没有幂等键时**:查询与执行之间有 check-then-act 竞态,对账救不了,只有单写栅栏能兜底(S7)。

## 10 秒演示:一个脏会话怎么搬家

```bash
# 1、造一个脏会话 s1:钉在 v1,挂着 1 笔在途调用
curl -s -X POST "localhost:8080/gateway/sessions?session=s1&version=1&pending=1"
#    {"sessionId":"s1","pinnedVersion":1,"epoch":0,"pendingOps":1,"owner":null,"state":"dirty"}

# 2、请求把 s1 从 v1 搬到 v2 → 409 交班单,钉住的版本先不动
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Migrate-From: 1" -H "X-Tool-Version: 2"
#    HTTP/1.1 409 Conflict
#    X-Handoff-Required: true
#    X-Handoff-Id: s1:e1:v1->v2
#    X-Epoch: 1
#    {"error":"handoff-required","handoffId":"s1:e1:v1->v2","epoch":1}

# 3、恢复者 A 认领交班单 → 200,会话钉到 v2
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Epoch: 1" -H "X-Tool-Version: 2" -H "X-Restore-Owner: worker-A"
#    HTTP/1.1 200 OK / X-Epoch: 1

# 4、恢复者 B 拿同一个 epoch 来认领 → 409 fenced(C4 栅栏)
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Epoch: 1" -H "X-Tool-Version: 2" -H "X-Restore-Owner: worker-B"
#    HTTP/1.1 409 Conflict
#    X-Fence-Error: fenced:already-claimed-by-worker-A

# 5、A 对完账、回写完成 → 会话干净
curl -s -X POST "localhost:8080/gateway/sessions/s1/complete?owner=worker-A"

# 6、再迁:干净会话直接改钉并 epoch + 1
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Migrate-From: 2" -H "X-Tool-Version: 3"
#    HTTP/1.1 200 OK / X-Epoch: 2
#    {"migrated":true,"session":"s1","epoch":2}
```

交互回放:

```bash
curl -s -X POST localhost:8080/api/replay -H 'Content-Type: application/json' \
  -d '{"scenario":"S5","strategy":"C3_ADAPTER"}'
#  trace: 查账 NOT_APPLIED → 契约指纹不一致(单位 分→元)→ 适配器 1200 分 = 12.00 元 → 1 笔 / 1200 分 → 正确

curl -s -X POST localhost:8080/api/replay -H 'Content-Type: application/json' \
  -d '{"scenario":"S4","strategy":"C1_MANIFEST"}'
#  台账记录丢失 + 盲重放 → 2 笔 / 2400 分 → 重复
```

## 说明

模型是显式模拟器,不是真跑 LLM 和支付网关。七类场景是手工定义的地面真相(迁移前这笔调用到底生效没有、
台账还记不记得、契约变没变、移交被消费几次),结论只取决于协议本身。想换假设就改
`Scenario` 里的七个枚举和 `ProviderLedger` 的幂等语义;五档策略在 `Strategy`,超时策略在 `QueryPolicy`。
