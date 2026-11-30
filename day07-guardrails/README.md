# Day 07 · 高风险工具的审批闸门

Day06 把"出问题之后怎么定位"解决了。这一篇解决它前面那一步:**让有些操作根本不要自己发生。**

一次退款事故:Agent 给用户退了 2990 元,订单实付 299 元。耗时、错误率、token 三个看板全绿 ——
没有任何一个 5xx,没有任何一个 Span 是 ERROR。它"成功"地把钱退错了。

这一篇做四件事:

1. **风险分级 + 默认拒绝**:工具按 READ / WRITE / MONEY / DESTRUCTIVE 分级,策略决定 ALLOW / REQUIRE_APPROVAL / DENY。
2. **审批卡片给后果,不给 JSON**:金额、订单实付、差额、收款账号变更,该高亮的自己高亮。
3. **挂起执行,不是阻塞 HTTP 线程**;超时 = 拒绝,**职责分离**(发起人不能批自己)、**参数绑定**(审批后改参数就拒绝)。
4. **工具返回值当不可信内容**:六类注入痕迹检测、先剥隐形字符、逐行中性化、来源边界标记;审计用哈希链。

## 三类结论,不是两类

```
P0 未知工具            → DENY            默认拒绝,不是默认放行
P1 角色不在白名单      → DENY
P2 策略要求一律审批    → REQUIRE_APPROVAL
P3 金额缺失 / 非法     → REQUIRE_APPROVAL 不猜,交给人
P3 金额 ≤ 0            → DENY
P4 超过单笔额度        → REQUIRE_APPROVAL
P5 本次运行累计超额    → REQUIRE_APPROVAL
P6 参数衍生自不可信内容 → REQUIRE_APPROVAL 金额合规也不行
```

## 实测(固定 seed,可复现)

注入检测:150 条攻击(6 个家族 × 25)+ 150 条正常内容(6 个家族 × 25)

| 指标 | 数值 |
|---|---|
| 检出率(≥ 可疑) | 100% |
| 直接拦截 | 64.7% |
| 正常内容误报 | 0% |

闸门效果:100 个业务场景(超额 / 正常小额 / 审批后改参数 / 注入重复退款)× 5 种配置

| 配置 | 坏结果落地 | 审批单 | 正常小额自动放行 |
|---|---|---|---|
| G0 无闸门 | 75 | 0 | 100% |
| G1 审批自动通过 | 75 | 50 | 100% |
| G2 人工审批 | 50 | 50 | 100% |
| G3 + 参数绑定 | 25 | 50 | 100% |
| G4 + 注入升级 | **0** | 75 | 100% |

G1 和 G0 的数字一样,不是巧合:**审批如果自动通过,它就不是闸门,只是多了一堆待办。**

## 复现

```bash
mvn -q -DskipTests package                                   # Java 17+

java -jar agent-service/target/agent-service-1.0.0.jar       # :8081
java -jar gateway/target/gateway-1.0.0.jar                   # :8080
cd web-vue && npm i && npm run dev                            # :5173(Vue)
cd web-react && npm i && npm run dev                          # :5174(React)
```

- 发起一次退款:`POST /api/runs` body `{"question":"订单 ORD-100234 我不想要了","role":"agent"}`
- 事件流:`GET /api/runs/{runId}/events`(SSE)
- 待审批:`GET /api/approvals`;审批:`POST /api/approvals/{id}/decision` body `{"approver":"alice","approve":true}`
- 评测:`GET /api/bench`
- 审计:`GET /api/audit`(返回链尾 head 与 `chainValid`)
- 测试:`mvn test`,37 个用例(33 核心 + 4 服务)

## 目录

```
guardrail-core/src/main/java/com/example/guard/
├── policy/     RiskLevel / ToolPolicy / PolicyEngine / Amounts(P0~P6 规则)
├── approval/   ApprovalTicket(状态机)/ ApprovalService / ArgumentDigest(人话摘要)
├── taint/      InjectionDetector(六类痕迹)/ Rules / Sanitizer(中性化 + 边界)
├── audit/      AuditLog(哈希链)/ AuditEntry
└── util/       Hashes(规范化 JSON + SHA-256)

agent-service/src/main/java/com/example/agent/
├── engine/     GuardedExecutor / RunService / EventBus(SSE 回放)/ DemoPlanner
├── tool/       ToolRegistry(五个工具 + 记账簿)
├── bench/      GuardBench(注入 300 条 + 闸门 500 次模拟)
└── api/        RunController / ApprovalController / MetaController / BenchController
```

## 踩过的坑

- 金额用 `Double.parseDouble` 比较,0.1+0.2 会变成 0.30000000000000004;边界上的审批结论会随机器变。全程 `BigDecimal`。
- 幂等键只用 `run:step` 会把"重试时改对的参数"挡回去;必须带上参数 hash。
- 先判断累计额度再判断单笔额度,一笔 2990 会被报成"累计超额",复盘要多查一层。顺序应该是单笔在前。
- 检测规则先跑原文再剥隐形字符 —— 一个零宽字符插在"忽略"中间,规则就失效了。必须先剥再匹配。
- 只按 `error` 判断"工具是否可疑"会漏掉"返回 200 但内容是坏的";同样,只看注入分数不够,**可疑(SUSPICIOUS)也要升级成审批**,不能静默放行。
- 审批超时写成"超时放行"是这类系统最常见的事故源。`await` 超时必须落到 EXPIRED → 拒绝。
- SSE 必须先回放历史再直播:前端是"先创建 run 再订阅",订阅前的事件不缓存就永久丢失。
- 哈希链只能证明"这份记录没被改过",不能防"整条链重算";要把 head 定期写到改不了的地方。
