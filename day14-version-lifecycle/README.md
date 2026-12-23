# Day 14 · 版本生命周期

钉住的版本,什么时候可以回收。

> 配套文章:https://blog.csdn.net/qwe86314/article/details/172949125

## 模块

```
lifecycle-core      核心库(无 Spring 依赖)
  workload/       Workload(90 天回合流)/ VersionCatalog(冻结区每 10 版一换)
  cache/          ChainCache(块级 LRU)+ Seg
  policy/         Policy(九个旋钮)/ MigrationMode(硬切 · 检查点)
  bench/          LifecycleSim(生命周期模拟器)/ LifecycleBench(四张表)/ Pricing
  registry/       VersionLifecycleRegistry(网关侧登记表:租约 + 回滚窗口 + 宽限期 + 在途)
agent-service      8081,把四张表、版本台账、调参包成 REST
gateway            8080,版本准入过滤器(409 钉版本 / 410 已回收 + 迁移目标)+ 虚拟时钟管理口
web-vue            Vue 3 控制台:四张表 + 版本台账 + 调参
web-react          React 18 同一套界面的另一版实现
```

## 跑

```bash
mvn -o -pl lifecycle-core test                          # 30 个用例:17 结论 + 10 登记表 + 3 报表
mvn -o -pl lifecycle-core test -Dtest=ReportTest        # 只打四张表
mvn -o -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar  # :8081
java -jar gateway/target/gateway-1.0.0.jar              # :8080
cd web-vue   && npm i && npm run dev                    # :5173
cd web-react && npm i && npm run dev                    # :5174
```

## 四张表

| 实验 | 问题 | 结论 |
| --- | --- | --- |
| 表 1 寿命阶梯 | 靠什么把版本送走 | 只靠空闲过期回收不掉(90 个版本永驻);最长寿命 7d 时合计最低(602 → 365 元/天) |
| 表 2 迁移方式 | 到期了怎么搬家 | 惰性 + 硬切 347 元/天、上下文 0%;惰性 + 检查点 378 元/天、保留 26%;立即迁移 57% 是白迁 |
| 表 3 租约扫描 | 分布式下 GC 只能看租约 | 租约 6h 制造 4,454 次误回收(410);168h 换回 0 次误回收 + 292 僵尸版本·天;回收延迟恒为 25h |
| 表 4 持有成本敏感性 | 一个热版本一天养它多少钱 | 持有 0 元 → 不回收;2 元 → 14d;6 元 → 7d;≥12 元 → 3d |

## 关键实现

- **两个时钟**:`lastTurn`(用户最后一次说话,管空闲过期)与 `lastLease`(租约最后续期,后台预热也会续、但不延后空闲过期)。两者混用会让已结束的会话被反复迁移、永远不死。
- **版本寿命 ≈ 最长寿命 + 空闲过期 + 2 天**:7d 寿命下版本实测平均活 380 小时(377~383)。所以最长寿命压到 7d 以下时,回收速度的瓶颈变成空闲过期。
- **冻结区每 10 版一换**:迁移落在同一冻结周期内,冻结点那 1,460 token 还能命中;跨周期连它也要重建。
- **网关准入**:会话第一次出现钉版本;报别的版本 409;版本被回收 410 + `X-Migrate-To`;放行时把 `X-Version-Lease` / `X-Version-Pin` 带回给客户端。

## 10 秒演示:一个版本从发布到回收

```bash
# 1、新会话 s1 钉 v1,拿到租约(0 + 24 = 24)
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Tool-Version: 1"
#    HTTP/1.1 200 OK / X-Version-Pin: v1 / X-Version-Lease: 24

# 2、报一个还没发布的版本
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Tool-Version: 2"
#    HTTP/1.1 409 Conflict / X-Version-Error: version-not-released

# 3、发布 v2(第 48 小时),拨表到 96h,GC;再拨 24h,GC
curl -X POST "localhost:8080/gateway/release?version=2&atHour=48"
curl -X POST "localhost:8080/gateway/clock?advanceHours=96" && curl -X POST localhost:8080/gateway/gc
curl -X POST "localhost:8080/gateway/clock?advanceHours=24" && curl -X POST localhost:8080/gateway/gc
#    第二次 GC:{"reclaimed":[1],"alive":1,"clock":120}

# 4、s1 带着 v1 回来:410 + 迁移目标
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Tool-Version: 1"
#    HTTP/1.1 410 Gone / X-Version-Error: version-reclaimed; migrate-to-v2 / X-Migrate-To: v2

# 5、s1 想直接报 v2:409,它仍钉在已被回收的 v1 上,必须先迁移
curl -i localhost:8080/api/health -H "X-Session-Id: s1" -H "X-Tool-Version: 2"
#    HTTP/1.1 409 Conflict / X-Version-Error: session-pinned-to-reclaimed-v1; migrate-to-v2
```

## 说明

模型是显式模拟器,不是真跑 LLM。三个常数决定绝对数字、决定不了方向:
`Pricing` 里的价格(输入 12 元/百万、命中 1/10、输出 36 元/百万)与持有成本
`HOLD_YUAN_PER_VERSION_DAY = 6.0`;`Workload` 里的会话构成(93.5% 短 / 5% 中 / 1.5% 长);
`LifecycleSim` 里的宽限期、回滚窗口(默认 24h)。表 4 专门用来把持有成本假设摊开,
换成你自己的数(比如 0.5 元或 24 元/版本·天)就能看到最优点移到哪。
