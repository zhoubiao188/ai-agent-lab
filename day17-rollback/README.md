# Day 17 · 退款 Agent 回滚演练

[CSDN 原文](https://blog.csdn.net/qwe86314/article/details/173252842) · [文章与案例推导](docs/article-day17-csdn.md)

用 7 个固定会话演练版本回切。虚拟时钟从发布时刻起算，单位为分钟。单进程内存演示，每次请求独立，不需要模型密钥或支付账户。没有外部资金操作。

## 启动

JDK 17+、Maven 3.9、Node.js 22。以下命令均从 day17-rollback 目录开始，每个服务单独开一个终端。

```bash
mvn clean verify
java -jar agent-service/target/agent-service-1.0.0.jar
```

```bash
java -jar gateway/target/gateway-1.0.0.jar
```

网关监听 127.0.0.1:18080，转发到 127.0.0.1:17781。Vue 和 React 共用 shared 下的样式与请求逻辑，保留目录结构，选一个前端即可。

```bash
cd web-vue
npm ci
npm run dev
```

Vue 默认打开 http://localhost:5173 ，React 把上面目录换成 web-react 后打开 http://localhost:5174 。两者均可运行 npm run build。类型检查分别用 npx vue-tsc --noEmit 和 npx tsc --noEmit。

## 验证

```bash
curl 'http://127.0.0.1:18080/api/preview?minute=37'
curl 'http://127.0.0.1:18080/api/preview?minute=38'
curl 'http://127.0.0.1:18080/api/replay?first=ROLLBACK'
curl 'http://127.0.0.1:18080/api/replay?first=DISPATCH'
```

- preview 接受 0 到 120 的整数，默认 10。eligible 包含 SWITCH 和 REOPEN_FIRST。第 37 分钟剩 A，第 38 分钟归零。预计完成时间是假设启动切换后的预算值。
- replay 固定第 10 分钟、会话 A，按指定顺序竞争 epoch 7。两次回放分别得到 v1 / 8 / NONE 和 v2 / 8 / IN_FLIGHT。dispatched 表示已占用派单资格。
- Rollback.java 管理时间表和决策。Handoff.java 演示原子竞争。RollbackTest.java 包括边界与 1,000 轮并发断言。数据库条件更新与 outbox 的生产设计见文章。
