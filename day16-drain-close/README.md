# Day 16 · 遗留排空通道什么时候能关

队列为空 ≠ 排空。遗留排空通道什么时候可以关、旧版本什么时候能从墓碑里真正删掉?

> 配套文章:https://blog.csdn.net/qwe86314/article/details/173151136

## 模块

```
close-core          核心库(无 Spring 依赖)
  domain/           Shape(K0~K6 七种「最后的在途调用」)/ Rule(G0~G5 六档判空口径)/ Verdict
  sim/              CloseSim(表1 + 交互回放)/ SealSim(表2)/ QuietSim(表3)/ TombstoneSim(表4)
  bench/            CloseBench(一次打印四张表)
agent-service       8081,四张表 + 交互回放包成 REST(/api/close /api/seal /api/quiet /api/tombstone /api/replay)
gateway             8080,排空闸门状态机:OPEN → SEALED → CLOSED(墓碑) → PURGED,按 X-Tool-Version 落成 200/410/404
web-vue             Vue 3 控制台:四张表 + 交互回放
web-react           React 18 同一套界面的另一版实现
```

## 跑

```bash
mvn -o -pl close-core test                             # 24 个用例(15 口径 + 8 生命周期 + 1 报表)
mvn -o -pl close-core test -Dtest=ReportTest           # 只打四张表
mvn -o -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar  # :8081
java -jar gateway/target/gateway-1.0.0.jar              # :8080
cd web-vue   && npm i && npm run dev                    # :5173
cd web-react && npm i && npm run dev                    # :5174
```

## 四张表

| 实验 | 问题 | 结论(1000 个待回收版本,种子 20261227) |
| --- | --- | --- |
| 表 1 六档判空口径 | 判空时看了哪几本账 | 误关:G0 880 → G1 630 → G2 410(+19 挂死)→ G3 194 → G4 100 → G5 0;G4 平均 4.3 分钟,比 G3(1.8 小时)快 25 倍 |
| 表 2 封口策略 | 排空通道还接不接新单 | 不封口 22.6% 的版本 30 天排不空;宽限 24h 平均持有 3.29 天(立即封口 0.59 天,5.6 倍);宽限 1h 0.76 天 |
| 表 3 静默窗 vs 逐笔销账 | 等 N 小时 vs 把账销完 | 静默窗 1h 误关 25.6% → 6h 13.7% → 24h 4.2% → 3d 1.2% → 7d 0.1% → 30d 0(但要等 30 天);G4 4.3 分钟 10%(只剩账外);G5 24h 0% |
| 表 4 墓碑保留期 | 关了之后残余往哪去 | 2,476 笔残余:关完就删全 404(904 个版本受影响);30 天仍 566 笔 404 / 416 个版本;90 天 363 / 295;365 天 147(全是审计回查);回调与旧客户端重试 365 天内清零 |

## 关键实现

- **七种「最后的在途调用」**:K0 已结清 12%、K1 排队中 10%、K2 执行中·租约健康 15%、K3 租约过期·僵尸执行 13%、K4 结果未知·T+1 定案 18%、K5 异步终态·等回调 22%(其中 10% 回调永久丢失)、K6 账外调用 10%。
- **G1 的漏洞是「租约过期 ≠ 停了」**:僵尸线程还活着,迟早带着原幂等键在通道落地;它不在队列、也不在租约表里。
- **G2 会挂死**:22% 的 K5 里有 10% 回调永久丢失,「等回调」计数永远不是 0,19 个版本 30 天都不敢关。
- **G3 的重查是赌时间**:封口后 +1h、+7h 各查一次,查无此单判失败;僵尸 13% 里只有 35% 在 7 小时内落地,85 个版本关早。
- **G4 逐笔销账**:覆盖账本里每一笔都要拿到终态凭据 —— 在途等它结束,无凭据的同键重放。快(4.3 分钟)又准(只剩账外 100 个);但账本里没有的那 10% 它看不见。
- **G5 = 写前意图 + 逐笔销账 + 24h 静默窗**:受理与记账同一个本地事务,账外不可能存在;代价是全部结清后再等 24 小时。
- **先封口再排空**:不封口,旧客户端每来一单就把排空终点往后推一截(P0 每版新收 34.28 单,22.6% 排不空);宽限 24h 平均多持有 5.6 倍。
- **墓碑分级**:热墓碑(回调/重试/幂等应答)留 90~365 天,审计回查走冷档案 —— 不要用「等够久」来删墓碑,用覆盖账本把每一笔销掉。

## 10 秒演示:一个版本的排空通道怎么关

```bash
# 1、登记 v1:未结清 1 笔
curl -s -X POST "localhost:8080/gateway/versions?version=1&unsettled=1"
# 2、封口:新调用一律 410 Gone(X-Drain-Decision: rejected-new-call)
curl -s -X POST "localhost:8080/gateway/versions/1/seal"
curl -i localhost:8080/api/health -H "X-Tool-Version: 1"
#    HTTP/1.1 410 Gone
#    X-Drain-State: SEALED
#    X-Drain-Decision: rejected-new-call
# 3、排空流量(带 X-Legacy: true)放行
curl -i localhost:8080/api/health -H "X-Tool-Version: 1" -H "X-Legacy: true"
#    HTTP/1.1 200 OK / X-Drain-Decision: legacy-accepted
# 4、未结清不为 0,关不掉:409
curl -i -X POST "localhost:8080/gateway/versions/1/close"
#    HTTP/1.1 409 Conflict  {"error":"not-drained:未结清 1 笔,关掉就是把它们变成幽灵调用"...}
# 5、强关(等于承认要制造幽灵调用)→ CLOSED,墓碑还在
curl -s -X POST "localhost:8080/gateway/versions/1/close?force=true"
# 6、迟到回调:墓碑收下,转对账账本
curl -i localhost:8080/api/health -H "X-Tool-Version: 1" -H "X-Callback: true"
#    HTTP/1.1 200 OK / X-Drain-State: CLOSED / X-Drain-Decision: tombstone-callback
# 7、普通调用:410,告知版本已关闭
curl -i localhost:8080/api/health -H "X-Tool-Version: 1"
#    HTTP/1.1 410 Gone / X-Drain-Decision: tombstone-gone
# 8、删墓碑 → PURGED;之后任何迟到消息只剩 404
curl -s -X POST "localhost:8080/gateway/versions/1/purge"
curl -i localhost:8080/api/health -H "X-Tool-Version: 1" -H "X-Callback: true"
#    HTTP/1.1 404 Not Found / X-Drain-Decision: no-tombstone
```

交互回放:

```bash
curl -s -X POST localhost:8080/api/replay -H 'Content-Type: application/json' \
  -d '{"shape":"K3_ZOMBIE","rule":"G3_RECONCILE"}'
#  → 误关:两次对账都说查无此单,7.0h 关掉;僵尸 24.0h 才在通道落地
curl -s -X POST localhost:8080/api/replay -H 'Content-Type: application/json' \
  -d '{"shape":"K3_ZOMBIE","rule":"G4_LEDGER"}'
#  → 安全关闭:122s 同键重放拿到终态凭据
```

## 说明

模型是显式模拟器,不是真跑 LLM 和支付网关。七种形态是手工定义的地面真相（封口那一刻这笔调用处在什么状态),
结论只取决于判空口径本身。想换假设就改 `CloseSim.draw` 里的分布与 `CloseSim` 顶部的时间常数
(REAPER 60s / REPLAY_AT 122s / RECON 1h、7h / QUIET 24h),想换版本组合就改 `Shape` 的 weight(合计 100)。
