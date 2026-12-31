# Day 18 · 退款 Agent 乱序对账

[CSDN 原文](https://blog.csdn.net/qwe86314/article/details/173344030) · [文章与实验推导](docs/article-day18-csdn.md)

离线模拟 R-731 的查单与回调。Spring Boot 3.5.16、Spring Cloud 2025.0.3、H2 内存库、Vue 3 与 React 18。规则输出下一步动作，无外部模型调用、支付或消息发送。每次回放创建独立的临时行，演练结束后清除。

## 启动

JDK 17+、Maven 3.9、Node.js 22。以下各段从 day18-evidence 目录开始，各开一个终端。

```bash
mvn clean verify
java -jar agent-service/target/agent-service-1.0.0.jar
```

```bash
java -jar gateway/target/gateway-1.0.0.jar
```

```bash
cd web-vue
npm ci
npm run dev
```

Vue 访问 http://localhost:5173 ，React 改用 web-react 目录和 http://localhost:5174 。两端都通过 Vite 代理到网关 18080，再到服务 17781。保留同级 shared 目录。类型检查用 npx vue-tsc --noEmit 或 npx tsc --noEmit，构建用 npm run build。

## 验证

```bash
curl -s http://127.0.0.1:18080/api/replay \
  -H 'Content-Type: application/json' \
  -d '["CALLBACK_PAID","NOT_FOUND","FINAL_REJECTED","QUERY_PAID"]'
```

输入 1 到 32 条模拟事件。上述四步 merged 依次为 PAID、PAID、REVIEW、REVIEW。lastWrite 只取本次消息，action 取自合并结果。另可传 PROCESSING（处理中）、WRONG_AMOUNT（回执 2990 分，预期 29900 分）。

- OutcomeTest 检查合并性质和 24 种到达顺序。
- ReplayTest 通过 MockMvc 测输入边界，并以两个独立事务竞争同一行，执行 100 轮。
- 模型假设同一退款尝试的最终成功与最终拒绝不能逆转。业务支持冲正时应按通道协议单独处理冲正事件。
