# Day 13 · 工具集版本化

一次工具块变更,到底谁付钱。

> 配套文章:https://blog.csdn.net/qwe86314/article/details/172370628

## 模块

```
toolver-core      核心库(无 Spring 依赖)
  catalog/        ToolDef / ToolBlock / Change / Layout / VersionScript(60 天 60 次变更的剧本)
  cache/          ChainCache(块级 LRU)+ Seg
  bench/          RetentionBench(变更账单)/ RolloutBench(60 天发布)/ WindowBench / GrayBench
agent-service     8081,把四个实验包成 REST
gateway           8080,强制钉版本 + 版本越界拦截
web-vue           Vue 3 控制台
web-react         React 18 控制台
```

## 跑

```bash
mvn -o -pl toolver-core test                              # 四张表 + 14 个用例
mvn -o -pl toolver-core test -Dtest=ReportTest             # 只打表
mvn -o -q -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar     # :8081
java -jar gateway/target/gateway-1.0.0.jar                 # :8080
cd web-vue && npm i && npm run dev                         # :5173
```

## 四张表

| 实验 | 问题 | 结论 |
| --- | --- | --- |
| 表 1 发布阶梯 | 七个开关各值多少钱 | 只有钉版本省钱(56.19 → 21.06 元/千轮),其余四个是正确性 |
| 表 2 变更账单 | 一次变更后前缀还剩多少 | L0 恒 0;L1 append 99.9% / delete 89.4% / reorder 30.6% |
| 表 3 发布窗口 | 攒几天发一次 | 钉版本时窗口完全不省钱;不钉时"周更"只是在攒罚款 |
| 表 4 灰度 | 灰度要不要先钉版本 | 不钉版本时 25% 灰度比全量还贵(35.52 vs 28.19) |

## 关键实现

- **链式前缀指纹**:`Chain.seg()` 把"前缀指纹 + 本段指纹"再哈希,前面动一个字节,后面全部不可达。
- **钉版本在网关强制**:会话第二次报不同版本 → 409;版本号超过已发布最高版本 → 409。
- **冻结点内容指纹**:`frozenDigest()` 让"偷偷改了一个冻结工具"变成一次可见的缓存失效,而不是拿旧字节比新请求。
- **墓碑**:`asDeprecated()` + 挪到尾部,删除从"在中间挖洞"变成"从尾部截一段",pin 错 23123 → 0。
