# ai-agent-lab

手写 AI Agent 的系列实战代码。每个目录对应 CSDN 上的一篇文章,可以独立运行。

| 日期 | 目录 | 主题 | 技术栈 |
| --- | --- | --- | --- |
| Day 01 | [`day01-agent-core`](./day01-agent-core) | 从零手写支持 Function Calling 与 SSE 流式输出的 AI Agent 服务 | Spring Boot 3.3 · Spring Cloud Gateway 2023 · Vue 3 · React 18 · SSE |
| Day 02 | [`day02-memory-redis`](./day02-memory-redis) | Redis 会话记忆 + 滚动摘要压缩 + 归档召回,支撑 50 轮长对话 | Spring Boot 3.3 · Redis(Lettuce + Lua) · Spring Cloud Gateway · Vue 3 · React 18 |
| Day 03 | [`day03-rag-vector`](./day03-rag-vector) | RAG 检索工程化:分块 + 混合召回(RRF)+ 特征重排 + 50 条召回评测集 | Spring Boot 3.3 · Spring Cloud Gateway · BM25/向量/IVF · Vue 3 · React 18 |
| Day 04 | [`day04-tool-reliability`](./day04-tool-reliability) | 工具调用可靠性:参数自纠正 + 超时重试 + 依赖并行 + 熔断降级 + 故障注入 | Spring Boot 3.3 · Spring Cloud Gateway · JSON Schema · Vue 3 · React 18 |
| Day 05 | [`day05-multi-agent`](./day05-multi-agent) | 多 Agent 协作:计划契约 + 静态校验 + 意图覆盖 + Critic 复核 + 一次重规划 | Spring Boot 3.3 · Spring Cloud Gateway · DAG 计划 · Vue 3 · React 18 |
| Day 06 | [`day06-observability`](./day06-observability) | 可观测与成本:20 个决策点台账 + 六信号嫌疑排序 + 尾部采样 + 200 条故障注入评测 | Spring Boot 3.3 · Micrometer · 虚拟时钟 · Vue 3 · React 18 |
| Day 07 | [`day07-guardrails`](./day07-guardrails) | 高风险工具闸门:风险分级 + 挂起审批 + 职责分离 + 参数绑定 + 注入防御 + 哈希链审计 | Spring Boot 3.3 · Spring Cloud Gateway · SSE · Vue 3 · React 18 |
| Day 08 | [`day08-settlement`](./day08-settlement) | 写操作的一致性:逆序补偿 + 不可逆边界 + 写前意图 + 六类对账差异 + 自愈与死信 | Spring Boot 3.3 · Spring Cloud Gateway · Saga · Vue 3 · React 18 |
| Day 09 | [`day09-db-idempotency`](./day09-db-idempotency) | 数据库层幂等:唯一索引抢占 + 状态机 CAS + 结果持久化 + `applied` 语义 | Spring Boot 3.3 · Spring Cloud Gateway · H2 · Vue 3 · React 18 |
| Day 10 | [`day10-idem-lifecycle`](./day10-idem-lifecycle) | 幂等键的生命周期:四种生成点 + 热/冷/账本三层保留 + 三种 TTL 错法量化 · [文章](https://blog.csdn.net/qwe86314/article/details/172178386) | Spring Boot 3.3 · Spring Cloud Gateway · H2 · 虚拟时钟 · Vue 3 · React 18 |
| Day 11 | [`day11-context-budget`](./day11-context-budget) | 上下文预算:分级淘汰 + 摘要降级 + 稳定前缀缓存 + 模型分级路由 | Spring Boot 3.3 · Spring Cloud Gateway · Vue 3 · React 18 |
| Day 12 | [`day12-tool-rag`](./day12-tool-rag) | 工具集按需加载:工具 RAG + 缓存友好排序 + 变更闸门 + 核心集回本点 | Spring Boot 3.3 · Spring Cloud Gateway · BM25 · Vue 3 · React 18 |
| Day 13 | [`day13-tool-versioning`](./day13-tool-versioning) | 工具集版本化:链式前缀指纹 + 会话钉版本 + 冻结点纪律 + 墓碑与灰度 · [文章](https://blog.csdn.net/qwe86314/article/details/172370628) | Spring Boot 3.3 · Spring Cloud Gateway · Vue 3 · React 18 |
| Day 14 | [`day14-version-lifecycle`](./day14-version-lifecycle) | 版本生命周期:会话寿命 + 迁移方式 + 租约回收 + 僵尸版本 · [文章](https://blog.csdn.net/qwe86314/article/details/172949125) | Spring Boot 3.3 · Spring Cloud Gateway · Vue 3 · React 18 |
| Day 15 | [`day15-migration-reconcile`](./day15-migration-reconcile) | 跨版本迁移的状态对账:交班单 + 到岸三态对账 + 契约适配 + 遗留排空 + epoch 栅栏 · [文章](https://blog.csdn.net/qwe86314/article/details/173102258) | Spring Boot 3.3 · Spring Cloud Gateway · Vue 3 · React 18 |
| Day 16 | [`day16-drain-close`](./day16-drain-close) | 遗留排空通道什么时候能关:判空口径 + 封口 + 静默窗与逐笔销账 + 墓碑保留期 · [文章](https://blog.csdn.net/qwe86314/article/details/173151136) | Spring Boot 3.3 · Spring Cloud Gateway · Vue 3 · React 18 |
| Day 17 | [`day17-rollback`](./day17-rollback) | 退款 Agent 的回滚窗口、逐会话决策与派单竞争 · [文章](https://blog.csdn.net/qwe86314/article/details/173252842) | Spring Boot 3.5 · Spring Cloud Gateway · Vue 3 · React 18 |
| Day 18 | [`day18-evidence`](./day18-evidence) | 退款回调与查单乱序、证据合并和行锁并发实验 · [文章](https://blog.csdn.net/qwe86314/article/details/173344030) | Spring Boot 3.5 · Spring Cloud Gateway · H2 · Vue 3 · React 18 |

## 为什么不用现成框架

Spring AI / LangChain4j 这类框架把 Agent 抽象得很好,但它们封装掉的部分恰恰是线上出问题时
你唯一需要看懂的部分:

- 工具调用的 arguments 是**增量分帧**到达的,按什么规则聚合?
- 模型同一步里先吐了一段"我先查一下"再发起工具调用,这段文本怎么撤回?
- 工具卡死 30 秒,怎么做到只中断工具而不炸掉整条对话?
- 记忆裁剪时丢了 `assistant(tool_calls)` 却留下 `tool` 结果,为什么下一次请求直接 400?

这个系列把这些问题一条条摊开写。先手写一遍,再选框架,才知道框架替你做了什么。

## 各篇速览

### Day 13 · tool-versioning

```
会话请求 ──▶ 网关:这个会话钉在哪个版本?(第一次见到就钉住,之后改版本 = 409)
              │
              └─▶ agent:按钉住的版本取工具块 → 链式前缀指纹 → 缓存命中判定
                     ├─ 冻结点(12 个入口,全版本字节相同,所有会话共用)
                     ├─ 会话子集(20 个,粘性)
                     └─ 弃用区(要删的先挪到尾部,下一版才真删)
```

- 60 天 / 每天 10,000 轮 / 6,000 活会话 / 7 种发布策略:63.59 → 21.06 元每千轮
- 钉版本一步降 62.5%,其余四个开关一分钱不省(它们买的是 0 次 500、9 次发布、9 个版本)
- 链式指纹:段内容没变、前面变一个字节,它也不可达——这才是前缀缓存的真实语义
- 14 个用例把每一条结论钉死:`mvn -o -pl toolver-core test`

```bash
cd day13-tool-versioning
mvn -o -pl toolver-core test                                  # 四张表 + 14 个用例
mvn -o -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar         # :8081
java -jar gateway/target/gateway-1.0.0.jar                     # :8080(会话改版本直接 409)
cd web-vue && npm i && npm run dev                             # :5173(四张表 + 前缀查看器)
cd web-react && npm i && npm run dev                           # :5174
```

### Day 15 · migration-reconcile

```
v1 会话要搬到 v2,手里还攥着一笔"扣了款、没回执"的调用
  ① 交班单 ──▶ 在途操作(原键 + 参数 + 契约指纹)+ 资源水线 + sha256
  ② 到岸对账 ─▶ 先查账本:APPLIED 回写 / NOT_APPLIED 才放 / UNKNOWN 挂起
  ③ 契约漂移 ─▶ 单位换算走适配器;工具下线走旧契约排空通道
  ④ 单一归属 ─▶ 会话槽位 epoch 抢占:同一个移交只认一个恢复者
```

- 五档配置 × 七类在途场景,2,100 次迁移:14.3% → 42.9% → 57.1% → 85.7% → 100%
- 只带清单不查账(C1)救得了已生效的(通道级原键去重),救不了台账丢失、单位漂移、下线工具
- 台账记录丢了(S4)还能救:交班单带"资源水线",拿业务单号回查支付通道
- 同名同参、语义翻转连 schema 指纹都看不见,只能靠语义版本号 + 回归用例
- 31 个用例把每一条结论钉死:`mvn -o -pl reconcile-core test`

```bash
cd day15-migration-reconcile
mvn -o -pl reconcile-core test                                # 四张表 + 31 个用例
mvn -o -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar        # :8081
java -jar gateway/target/gateway-1.0.0.jar                    # :8080(脏会话 409 交班单 / 重复认领 409 fenced)
cd web-vue && npm i && npm run dev                            # :5173(四张表 + 交互回放)
cd web-react && npm i && npm run dev                          # :5174
```

### Day 16 · drain-close

```
封口 t=0,还有一笔"最后的在途调用"
  G0 队列判空       ──▶ queue.size()==0          误关 88.0%
  G1 + 在途租约     ──▶ 租约表归零               误关 63.0%
  G2 + 等回调归零   ──▶ 回调永久丢失就永远不关    误关 41.0% + 挂死 1.9%
  G3 + 对账重查两次 ──▶ 查无此单判失败            误关 19.4%
  G4 逐笔销账       ──▶ 无凭据就同键重放          误关 10.0%(只剩账外),4.3 分钟
  G5 + 写前意图     ──▶ 账外不可能存在 + 24h 静默 0 误关,1.0 天
```

- 六档判空口径 × 1,000 个待回收版本:误关 880 → 630 → 410(+19 挂死) → 194 → 100 → 0
- 队列为空 ≠ 排空:租约过期 ≠ 停了(僵尸)、回调会永久丢失、对账重查是赌时间
- 逐笔销账不是更慢是更快:平均 4.3 分钟,比等回调(20.6 分钟)、重查两次(1.8 小时)都短
- 先封口再排空:不封口 22.6% 的版本 30 天排不空;宽限 24 小时平均多持有 5.6 倍
- 静默窗从 1h 拉到 30 天(误关 25.6% → 0),逐笔销账 + 写前意图 24 小时就到 0
- 墓碑:关完就删 2,476 笔残余全 404;留 365 天仍剩 147 笔审计回查,回调与重试已清零
- 24 个用例把每一条结论钉死:`mvn -o -pl close-core test`

```bash
cd day16-drain-close
mvn -o -pl close-core test                                    # 四张表 + 24 个用例
mvn -o -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar        # :8081
java -jar gateway/target/gateway-1.0.0.jar                    # :8080(封口 410 / 未排空 409 / 墓碑 410 / 删墓碑 404)
cd web-vue && npm i && npm run dev                            # :5173(四张表 + 交互回放)
cd web-react && npm i && npm run dev                          # :5174
```

## 各篇速览(续)

### Day 01 · agent-core

```
用户提问 ──▶ LLM(带工具声明) ──流式──▶ 前端
              ├─ 只回文本        ──▶ 结束
              └─ 要调工具       ──▶ 执行 ──▶ 结果回填 ──▶ 下一轮(最多 maxSteps)
```

- 5 个真实工具:时间、计算器(手写递归下降解析器,零 RCE 风险)、天气、BM25 知识库检索、幂等工单
- 双 provider:`mock`(无需 Key,开箱即跑)/ `openai`(兼容 DeepSeek、通义、Moonshot、vLLM、Ollama)
- 生产必备件:滑动窗口记忆、令牌桶限流、工具级超时、Micrometer 指标、`X-Request-Id` 全链路追踪
- 15 个单元测试 + GitHub Actions CI

```bash
cd day01-agent-core
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar              # :8080
cd web-vue && npm i && npm run dev                       # :5173
```

### Day 02 · memory-redis

```
用户提问 ──▶ 会话锁 ──▶ 水位判断 ──▶ 折叠最早整轮 ──▶ 摘要合并(增量)
              │                        └─▶ 归档 Redis LIST ──┐
              ├──▶ 归档召回(BM25-lite)◀───────────────────────┘
              └──▶ 上下文 = 规则 + 工具 + 摘要 + 关键事实 + 召回片段 + 活跃窗口
```

- 压缩只按整轮切,结构上保证 `assistant(tool_calls)` 与 `tool` 结果不被拆散
- 摘要 + 关键事实双轨:单号/金额/日期由正则保真,不交给模型改写
- 失败降级链:摘要超时 → 本地规则摘要 → 连续失败熔断
- 50 轮压测:7400 token 全量回放 → 743 token 稳定窗口,压缩 15 次,关键信息零丢失
- 35 个单测 + 7 个 Redis 集成测试(Lua CAS / LTRIM / TTL 全覆盖)

```bash
cd day02-memory-redis
mvn -q -DskipTests package
java -jar memory-service/target/memory-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar                 # :8080
cd web-vue && npm i && npm run dev                          # :5173
```

### Day 03 · rag-vector

```
文档 ──▶ 结构化分块(## 小节 → 句子 → 代码块原子)
          ├──▶ BM25 倒排(中文 bigram)──┐
          └──▶ 向量索引(flat / IVF)──┤
                                      ▼
                          RRF 融合 ──▶ 特征重排 ──▶ top-k 上下文
                                      ▼
                             引用式 SSE 生成(citations → delta)
```

- 分块三层:先按 `##` 切小节,再按句子打包到 520 字,相邻块重叠 90 字;代码围栏整块不切
- 中文不引第三方分词器,bigram + 英文驼峰拆解,BM25 分词与向量分词彻底解耦
- 融合用 RRF(只用名次,对量纲免疫),重排用五个可解释特征,α 由评测集扫描标定(实测 0.2 最优)
- 50 条人工标注评测集,输出 Recall@1/3/5、MRR、NDCG@5、P50/P95,按查询类型拆解 + 失败样本
- 实测:BM25 MRR 0.953 > 向量 0.913;融合把 R@5 从 0.97 提到 0.98;重排只值 +0.009 MRR
- 零依赖可跑:本地字符 n-gram 哈希向量 + mock LLM;换环境变量即可接 OpenAI / DeepSeek

```bash
cd day03-rag-vector
mvn -q -DskipTests package
java -jar rag-service/target/rag-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar           # :8080
cd web-vue && npm i && npm run dev                    # :5173(Vue)
cd web-react && npm i && npm run dev                  # :5174(React)
```

### Day 04 · tool-reliability

```
任务 ──▶ 规划器 ──▶ 参数预检/修复 ──▶ 依赖就绪调度 ──▶ 单次调用:
                        │                 │              ├─ 预算 → 熔断 → 故障注入
                        ▼                 │              ├─ 带超时执行 → 错误分类
                  回灌模型一次            │              ├─ 指数退避 + 抖动重试
                  (只回灌一次)            │              └─ 读可降级 / 写绝不
                                          ▼
                                      结果汇总 + SSE 时间线
```

- 参数修复两层:确定性规则(键名别名/字符串转数字/枚举归一/丢多余字段)+ 把剩余错误原文回灌一次
- 重试四条铁律:只重试可重试类型、非幂等写一律不重试、退避带抖动、Retry-After 超上限就放弃
- 并行不是分层而是依赖就绪调度:6 个调用从 723ms 降到 352ms;分层会让报价单白等物流 200ms
- 熔断按工具独立 + 半开单探测 + 最小样本量,避免低流量工具被偶发抖动熔断
- 确定性故障注入:同 seed + 同任务 → 同一批故障序列,L0~L3 四组配置可比
- 实测 120 任务 × 4 配置:36.7% → 65.0% → 87.5% → 87.5%,失败分解显示最后 12.5% 全是业务拒绝与非幂等写接口
- 把工单接口改成幂等后再跑:L2/L3 均 95.0% —— 机制的天花板由业务语义决定
- 60 个测试,含两组对照实验本身

```bash
cd day04-tool-reliability
mvn -q -DskipTests package
java -jar tool-service/target/tool-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar             # :8080
cd web-vue && npm i && npm run dev                     # :5173(Vue)
cd web-react && npm i && npm run dev                   # :5174(React)
```

### Day 05 · multi-agent

```
用户诉求 ──▶ Planner ──▶ 计划(DAG) ──▶ 静态校验 ──┬─ 不通过 ──▶ 重规划一次(只改结构)
                          │                      │
                          ├─▶ 意图覆盖核对 ──────┴─ 缺口 ──▶ 机械补步(不用模型)
                          │
                          ▼
                    Executor(按拓扑序,复用已完成步骤)
                          │
                          ▼
                    Critic ──▶ PASS / PATCH / REPLAN / FAIL ──▶ 交付或如实报告
```

- 计划不是列表而是 DAG:环、悬空依赖、数据流断没断,只有图能表达
- 每个步骤声明 `covers / produces / consumes / dependsOn`,计划才从"一串调用"变成"可以被验收的契约"
- 三类拆错三种修复成本:拆漏(机械补步,便宜)、拆错(必须重规划,且要在写之前)、拆多(只能静态看)
- 静态校验九条规则,真正救命的是三条:引用未声明依赖、重复步骤、写操作参数不可溯源
- 事后复核查"承诺是否兑现"而不是"步骤是否成功";但查不出拆多,所以两层都不能省
- 重规划三条纪律:只改结构、复用已完成步骤、写失败绝不重试;幂等键必须由请求内容派生
- 实测 20 任务 × 4 配置:C0 50.0%(假成功 10)→ C1 30.0%(只拦不修,但错误写操作 5 → 0)→ C2 55.0% → C3 100.0%,重规划 9 次
- 49 个测试,含"假成功""拆多不可复核""重规划不重放写操作"的固化用例
- 配套文章:[多 Agent 把任务拆错了,为什么每一步都返回 200](https://blog.csdn.net/qwe86314/article/details/171478904)

```bash
cd day05-multi-agent
mvn -q -DskipTests package
java -jar multi-agent-service/target/multi-agent-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar                          # :8080
cd web-vue && npm i && npm run dev                                   # :5173(Vue)
cd web-react && npm i && npm run dev                                 # :5174(React)
```

### Day 06 · observability

```
一次运行 ──▶ 20 个决策点台账(chosen / basis / confidence / margin / alternatives)
              │
              ▼
        Span 树 + 瀑布图(决策点画成时间点标记)
              │
              ▼
        六信号嫌疑排序 ──▶ 3 张卡片:分数构成 + 可核对证据 + 被否掉的选项
                          └─ 证据覆盖规则:唯一能核对的证据不许被挤掉
```

- Span 只记录"做了什么",决策台账记录"为什么这么选";没有台账的 trace 只能告诉你结果,不能告诉你原因
- `margin` 用相对差距且排除 chosen 自身,`margin = 0` 意味着"选的并不比被否掉的好",这是选错而不是接近
- 并行步骤的 `selfTime` 必须按区间并集合并:子耗时之和能大于父耗时,直接相减会算出负数
- 信号归一化必须用跨运行的绝对量:用"占本次运行比例"时,单次 LLM 调用恒为 100%,排序直接失效
- 完整性分"已落地 / 护栏拦下"两档:试算拒绝是护栏报警,方向在上游决策;写入回显不一致才是现场
- 200 条确定性故障注入(5 类 × 40,虚拟时钟 + seed 派生,连跑三次逐位一致):R@1 / R@3 / MRR 全 1.0
- 三条基线:第一个报错的 Span 0.40、最慢 0.20、最贵 0.20 —— 阅读量从 29.8 个 Span 压到 3 张卡片
- 调参记录比结果重要:0.40 → 0.80 是改度量口径(spanId → Span 名),0.80 → 1.00 是给完整性加一维
- 成本口径三个坑:单次成本按成功次数摊、重试放大用"尝试数 / 首次尝试数"、沉默失败率只算"无 ERROR 但完整性失败"
- 尾部采样:失败 / 低可信度 / 完整性失败必留,其余按 traceId 哈希;采样只决定上报,不决定存储
- 49 个测试,含"护栏让位上游决策""证据覆盖规则生效""并行 selfTime 不为负"的固化用例

```bash
cd day06-observability
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar               # :8080
cd web-vue && npm i && npm run dev                        # :5173(Vue)
cd web-react && npm i && npm run dev                      # :5174(React)
```

### Day 07 · guardrails

```
工具调用 ──▶ 策略(P0~P6) ──┬─ ALLOW ──────────────▶ 执行
                            ├─ REQUIRE_APPROVAL ──▶ 挂起 + 卡片 ──▶ 人批准 ──▶ 校验参数 hash ──▶ 执行
                            └─ DENY ──────────────▶ 拒绝
执行后 ──▶ 返回值按不可信内容检测 ──▶ 中性化 + 边界标记 ──▶ 污染标记升级后续调用为审批
全程 ──▶ 哈希链审计(POLICY / APPROVAL / EXECUTE / ARGS_MISMATCH)
```

- 三类结论而不是两类:少了 DENY,审批队列会被绝不该发生的调用淹没;少了 APPROVE,Agent 只能查东西
- 卡片回答"后果"不是"参数":金额、订单实付、差额、收款账号变更,该标红的标红
- 挂起用 `wait` 不用轮询;超时落 EXPIRED 并按拒绝处理 —— "超时放行"是这类系统最常见的事故源
- 职责分离(发起人不能批自己,409)+ 参数绑定(审批后改参数,hash 对不上就拒绝)
- 工具返回值一律不可信:六类痕迹检测、先剥隐形字符再匹配、逐行中性化、`<<UNTRUSTED>>` 边界
- 注入检出 150/150,直接拦截 64.7%(其余转人工),正常内容 150 条误报 0
- 100 个业务场景 × 5 种配置:坏结果落地 75 → 75 → 50 → 25 → 0;"审批自动通过"和"没有闸门"一样差
- 正常小额自动放行率始终 100% —— 闸门能不能长期活下去看的是这个数
- 37 个测试:金额解析、单笔/累计顺序、自审拒绝、超时过期、TOCTOU、哈希链篡改、端到端审批流
- 配套文章:[Agent 退了 2990 元,订单只值 299:给高风险工具装一道审批闸门](https://blog.csdn.net/qwe86314/article/details/171652853)

```bash
cd day07-guardrails
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar               # :8080
cd web-vue && npm i && npm run dev                        # :5173(Vue)
cd web-react && npm i && npm run dev                      # :5174(React)
```

### Day 08 · settlement

```
S1 createOrder ──▶ S2 reserveStock ──▶ S3 charge ──▶ S4 markPaid ──▶ S5 ship ──▶ S6 notify
   可补偿            可补偿             可补偿         可补偿        不可逆      不可逆
                                                                    └─ 补偿边界

失败 ──┬─ FAILED ────────────▶ 逆序补偿 ──▶ 补偿失败 ──▶ 死信 + 人工
       └─ UNCERTAIN(超时) ───▶ 挂起,交对账 ──▶ 补记 / 补状态 / 关意图
全程 ──▶ 追加日志(INTENT → 结果),只追加不修改
```

- 失败分三种不是两种:`SUCCEEDED / FAILED / UNCERTAIN`,超时不是失败,当失败处理会凭空退钱
- 补偿是"再发一个反向业务请求",不是 rollback:有自己的幂等键(`sagaId:cmp:stepId:hash(args)`)、自己的失败模式、自己的审计
- 不可逆步骤是补偿边界:一旦成功,它和它之前的一律不动,直接进人工;所以不可逆动作必须排在最后
- 写前意图:先记"我要做什么"再调用,崩溃点从"什么都没记"变成"有意图没结论",对账可以补
- 对账只信金额和幂等键,不信状态字段;六类差异里只自动修幂等的三类(补记、补状态、关意图)
- 200 笔订单 × 5 种配置:裸执行 41 笔卡中间态、系统少记 3528 元且无人知晓;对账后账面归零但 23 笔"钱收了货没发";"超时当失败"把中间态压到 6,代价是 8 笔空退 + 32 单人工
- 23 个测试:SagaExecutor 9 + Reconciler/Healer 8 + 评测 5 + 单笔追踪 1
- 配套文章:[钱已经出去了,订单还停在待支付:Agent 执行失败之后的补偿与对账](https://blog.csdn.net/qwe86314/article/details/171657901)

```bash
cd day08-settlement
mvn test                                                 # 23 个用例,含 200×5 评测
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar   # :8081
java -jar gateway/target/gateway-1.0.0.jar               # :8080
cd web-vue && npm i && npm run dev                       # :5173(Vue)
cd web-react && npm i && npm run dev                     # :5174(React)
```

### Day 09 · db-idempotency

```
idem_record(idem_key PK)  ──▶ 同一个请求     ── 抢占是一条 INSERT,不是 if
orders.status WHERE status=? ──▶ 同一次跃迁  ── affected=0 就是"不是我干的"
uk_ledger(order_id,entry)  ──▶ 同一笔钱     ── 前面全烂了也兜得住
```

- 幂等不在 `if` 里:抢占是一条 `INSERT`,冲突检测的原子性由主键索引给,不是由你的代码给
- `Claim` 分四种不是两种:`Granted / Replayed / InFlight / Mismatch`;同键不同体必须报错,静默返回旧结果是欺骗
- `InFlight` 不能直接回 409:等 500ms 拿到结果,12 个并发从"1 个 200 + 11 个 409"变成 12 个 200(11 个重放)
- 唯一索引挡不住"不同键同一意图":A3 在 S2 剧本里通知条数 12.00,和裸执行一模一样
- 副作用按 `applied` 触发,不按 200 触发:`applied` 只能来自条件更新的 affected rows
- 7200 次并发调用(60 单 × 12 线程 × 3 剧本 × 5 配置):账本五档全是 1.00;S3 已取消订单只有 A4 做到 0 错乱,其余四档把 60 张废单全改成已支付且不报错
- 9 个用例:重放逐字节一致、同键不同体 422、4xx 释放键、5xx 保留键、状态机拒绝跳步、CAS 只赢一次、账本拒第二笔、12 键抢 1 次跃迁

```bash
cd day09-db-idempotency
mvn -pl idem-core test                                    # 9 个用例,约 6 秒
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar    # :8081
java -jar gateway/target/gateway-1.0.0.jar                # :8080(缺幂等键直接 400)
cd web-vue && npm i && npm run dev                        # :5173(Vue)
cd web-react && npm i && npm run dev                      # :5174(React)
```

### Day 10 · idem-lifecycle

```
幂等键的三个独立问题
  ① 何时生成 ──▶ 客户端UUID / 服务端建单 / 内容哈希 / Agent步骤   寿命 = 生成它的对象的寿命
  ② 存在哪   ──▶ 同库不同事务 + 唯一索引 + 超时回收                与副作用同源
  ③ 何时能删 ──▶ 热 24h ─▶ 冷 90d ─▶ 账本永久                      三个尺度,不是三个 if
```

- 键的寿命等于生成点的寿命:客户端 UUID 只输给"客户端重建意图";服务端建单派生会被 Agent 重规划带走;内容哈希一笔不多扣却误杀 20% 真实复购;`taskId:stepId` 在重规划时 60/60 全崩
- 24 小时 TTL 在秒级重试上零重复,在离线队列(50h)和跨天批处理(7d)上各漏 48 笔,且全部返回 200
- 硬删换归档:同样 24h 热窗口,L4/L5 在三条重试曲线上的重复扣款都是 1.00 之外的 0;冷表 37 天留存 120 行/120 单
- 归档的响应会漂移(144~150 单拿不到原 chargeId):没重复扣款 ≠ 幂等,重放必须字节一致或显式降级
- 账本唯一索引能把重复钱打到 0,但 48 单停在"钱出去了、单还是 CREATED":幂等只防第二次伤害,不负责完成第一次
- 12 个用例:抢占前先查冷表(否则归档白做)、清扫幂等、卡死 IN_FLIGHT 只回收超时的、4xx 释放键、5xx 保留键、内容键误杀复购

```bash
cd day10-idem-lifecycle
mvn -pl life-core test                                    # 12 个用例,含 18 组评测
mvn -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar    # :8081
java -jar gateway/target/gateway-1.0.0.jar                # :8080(写操作缺 X-Idem-Key 直接 400)
cd web-vue && npm run dev                                 # :5173(Vue,可手动把时钟推过 24 小时)
cd web-react && npm run dev                               # :5174(React)
```

## 路线图
- [x] Day 01 Agent 编排核心 + SSE + 双前端
- [x] Day 02 会话持久化:Redis 记忆 + 摘要压缩 + 归档召回,支撑 50 轮长对话
- [x] Day 03 RAG:混合检索 + 重排 + 召回评测集,量化效果
- [x] Day 04 工具调用可靠性:并行、超时重试、参数自纠正、故障注入
- [x] Day 05 多 Agent 协作:计划契约、意图覆盖、Critic 复核与重规划
- [x] Day 06 可观测与成本:决策台账、Span 树、六信号嫌疑排序、200 条故障注入评测
- [x] Day 07 高风险工具闸门:风险分级、挂起审批、职责分离、参数绑定、注入防御、哈希链审计
- [x] Day 08 写操作一致性:逆序补偿、不可逆边界、写前意图、对账自愈与死信
- [x] Day 09 数据库层幂等:唯一索引、状态机 CAS、结果持久化与 `applied` 语义
- [x] Day 10 幂等键生命周期:四种生成点、热/冷/账本三层保留、24h TTL 的量化反驳
- [x] Day 11 上下文预算:分级淘汰、稳定前缀缓存、模型分级路由(实测成本降到全大模型的 21%)
- [x] Day 12 工具集按需加载:工具 RAG、选错代价、工具集变化如何不破缓存
- [x] Day 13 工具集版本化:链式前缀指纹、钉版本、冻结点、墓碑与灰度
- [x] Day 14 版本生命周期:会话寿命、迁移方式、租约回收、僵尸版本与 410 迁移
- [x] Day 15 跨版本迁移的状态对账:交班单、到岸三态对账、契约适配、遗留排空与 epoch 栅栏
- [x] Day 16 排空通道什么时候能关:六档判空口径、封口策略、静默窗与逐笔销账、墓碑保留期
- [x] Day 17 回滚窗口：截止时间、状态兼容性、在途退款对账与并发回放
- [x] Day 18 退款对账：乱序回执、终态冲突和并发合并

## License

MIT
