# Spring Boot 实战：退款明明成功了，AI Agent 为什么又说查不到？

客服问：“R-731 那笔 299 元退了吗？”

09:00:02，Agent 回答“通道已确认退款成功”。一秒后刷新，页面却显示“暂无记录，正在核实”。两次请求都返回了 HTTP 200，数据库也没有报错。

这是接着[上一篇回滚演练](https://blog.csdn.net/qwe86314/article/details/173252842)做的模拟实验。上篇把超时的 R-731 留给了对账任务。今天给它安排两条消息，看看**一条内容完全正确的旧响应，怎样把已经查清的退款写回未知**。

[GitHub 完整源码，含 Spring Boot、Spring Cloud Gateway、H2、Vue 3、React 18 和测试](https://github.com/zhoubiao188/ai-agent-lab/tree/main/day18-evidence)

## 1. 先把日志按两个时间排一次

假设退款通道的查询副本存在延迟。下面是构造的时序，两个时间都取自同一条演练时间线。

| 事件 | 观察到结果 | 到达本地 | 内容 |
| --- | --- | --- | --- |
| Q1 查询读取副本 | 09:00:01 | 09:00:03 | NOT_FOUND |
| C1 成功回调 | 09:00:02 | 09:00:02 | PAID，29900 分 |

Q1 读到的是第 1 秒的副本。它回来的时候，C1 已经把成功写进库了。假如两个入口共用下面这句更新，最后一次提交的 Q1 就赢了。

```sql
UPDATE refund SET outcome = ? WHERE id = ?
```

给 SQL 加行锁，严格按 C1、Q1 的顺序串行执行，结果依然会错。锁能排队，**排好队以后允许每条消息改什么**，得由业务定义。

这里还有个容易遗漏的细节。查无记录只能说明 Q1 没看到这笔单。如果工具把这个响应翻译成“退款失败，可重新发起”，模型就可能顺着这个建议再次调用退款工具。给提示词多加一句“请谨慎操作”，也补不回适配器已经丢掉的信息。

## 2. 用四个状态表达目前知道的事实

先约定演练通道的语义。每次只讨论同一商户、同一笔退款尝试、同一币种。成功和最终拒绝都是不可逆的终态。拒绝指通道明确确认该笔退款未执行且不会再执行。网络超时、HTTP 500、暂时查不到都没有这层含义。

可以把本地状态理解为手上有哪些终态证据。

| 本地状态 | 已知事实 | Agent 下一步 |
| --- | --- | --- |
| UNKNOWN | 暂无终态证据 | 按原单号查询 |
| PAID | 已确认退款成功 | 停止重试，报告通道结果 |
| REJECTED | 已确认最终拒绝 | 停止重试，说明拒绝 |
| REVIEW | 终态相互矛盾，或金额异常 | 暂停自动处理，转人工 |

忽略金额异常时，前四种情况刚好对应空集、只有成功、只有拒绝、两者都有。两条消息合并就像取集合的并集。遇到金额不匹配时，额外触发人工复核，后续普通回执也不能自动解除。

下面是项目里 Outcome.java 的完整合并方法。

```java
public Outcome merge(Outcome incoming) {
    if (incoming == UNKNOWN || incoming == this) {
        return this;
    }
    if (this == UNKNOWN) {
        return incoming;
    }
    return REVIEW;
}
```

逐行代入一次。PAID 收到 NOT_FOUND，适配器把后者映射成 UNKNOWN，第一处 return 保留 PAID。接着收到 FINAL_REJECTED，两个已知终态不同，走到最后一行。再来十条成功回调，REVIEW 依旧保留。

为什么不直接给状态排个优先级，规定成功最大？假设查单明确拒绝，回调却说成功。取最大值会把冲突藏起来。值班同学恰恰需要看到这两条原始记录，再去核对商户号、退款尝试号和通道流水。

另一个例子是 WRONG_AMOUNT。页面展示 R-731 预期 299.00 元，收到的成功回调只有 29.90 元。Observation.evidence 先按分核对 29900 和 2990，直接给出 REVIEW。若业务允许分次退款，要把每次部分退款定位到独立的尝试，再与该次申请额核对。

## 3. 把四条消息的 24 种顺序全部跑完

用四个不同事件标识，分别代表查无记录、处理中、回调成功、查单成功。两个成功来自不同入口，金额一致。用脚本经 Spring Cloud Gateway 逐组请求，记录每组最后一行。

| 输入 | 排列数 | 末次覆盖 | 合并结果 |
| --- | ---: | --- | --- |
| 查无记录、处理中、回调成功、查单成功 | 24 | 12 次 UNKNOWN，12 次 PAID | 24 次 PAID |
| 回调成功、最终拒绝、查单成功 | 6 | 4 次 PAID，2 次 REJECTED | 6 次 REVIEW |
| 金额错误的成功回调、正常成功回调 | 2 | 1 次 PAID，1 次 REVIEW | 2 次 REVIEW |

第一行还可以手算。末位放查无记录或处理中有 2 种选法，前面 3 条各有 3! 种排列，所以 2 × 6 = 12。**12/24 是这组输入的排列计数。** 线上各条路径的延迟不同，估算线上回退率还得看实际到达顺序。

如果只测“成功以后再来一次成功”，两种实现都会通过。仓库里的 OutcomeTest 还遍历了所有四种状态，检查下面三个性质。

- 幂等性，重复处理同一事实，结果相同。
- 交换律，查单先到或回调先到，最终状态相同。
- 结合律，先在一批里合并两条再处理第三条，与换一种分组的结果相同。

这些性质保证同一批事实最终收敛。中途能看见的内容仍会不同。先收到成功再收到拒绝，第一步确实可能已经给客户发过成功通知。数据库状态更新无法撤回那条通知。

## 4. Java 算对了，两笔事务仍然可能各丢一半

线程 A 和 B 都读出 UNKNOWN。A 合并成功得到 PAID，B 合并最终拒绝得到 REJECTED。各自在内存里算得都对，但两个 UPDATE 无论谁最后提交，都丢了另一条证据。

在这个小项目里，我用 Spring JDBC 和 H2 做了一个最小实现。把读取、合并、更新放在同一事务，读取时锁住已存在的退款行。

```java
@Transactional
public Outcome accept(UUID id, Observation observation) {
    Entry row = jdbc.queryForObject(
            "SELECT amount_cents, outcome FROM refund WHERE id = ? FOR UPDATE",
            (rs, index) -> new Entry(rs.getLong(1), Outcome.valueOf(rs.getString(2))), id);
    Outcome next = row.outcome().merge(observation.evidence(row.cents()));
    if (next != row.outcome()) {
        jdbc.update("UPDATE refund SET outcome = ? WHERE id = ?", next.name(), id);
    }
    return next;
}
```

这里有两个前提。第一，发起退款前已建好本地意图行。查不到本地行时，锁不到要合并的目标，需要先保留孤立回执，并按业务键查找归属。第二，先在事务外完成远程查单，再进入短事务，避免把通道的网络等待时间变成行锁等待时间。

网页每次回放都创建一个临时 UUID，在同一事务中顺序处理整组事件，返回轨迹后无需保留演练数据。单看网页验证不了并发。ReplayTest 另起两个工作线程，用 CyclicBarrier 同时放行，让它们通过 Spring 代理各自开启事务。等两个 Future 完成，再送一个没有新证据的 NOT_FOUND，读回结果应当是 REVIEW。此次 100 轮都通过。

这 100 轮验证的是当前 H2 环境里的实现。换成业务库时，要在实际隔离级别下验证锁等待、事务回滚和重试。生产还需保存原始回执、来源和唯一事件号。若状态变化需要发通知，可在同一事务写入带唯一业务键的 outbox 记录，投递端按该键去重。重复合并不改变状态，重复发短信却会打扰客户。

## 5. 本地跑一遍，再让两套前端反转顺序

环境用 JDK 17+、Maven 3.9、Node.js 22。示例用固定数据模拟通道，Agent 的下一步由 Java 规则决定，无需模型密钥和支付账户。以下两个终端都从 day18-evidence 目录启动服务。

```bash
git clone --depth 1 https://github.com/zhoubiao188/ai-agent-lab.git
cd ai-agent-lab/day18-evidence
mvn clean verify
java -jar agent-service/target/agent-service-1.0.0.jar
```

```bash
java -jar gateway/target/gateway-1.0.0.jar
```

在另一个终端向网关发一组乱序事件。

```bash
curl -s http://127.0.0.1:18080/api/replay \
  -H 'Content-Type: application/json' \
  -d '["CALLBACK_PAID","NOT_FOUND","FINAL_REJECTED","QUERY_PAID"]'
```

响应中的 lastWrite 表示只采纳当前消息，merged 表示合并历史证据，action 是可供 Agent 执行的下一步。第二条和第四条最值得对照。

```json
{"event":"NOT_FOUND","lastWrite":"UNKNOWN","merged":"PAID","action":"STOP_PAID"}
```

```json
{"event":"QUERY_PAID","lastWrite":"PAID","merged":"REVIEW","action":"MANUAL_REVIEW"}
```

进入项目里的 web-vue 或 web-react 目录，运行下面的命令。

```bash
npm ci
npm run dev
```

Vue 默认端口 5173，React 默认端口 5174。页面初始两条事件就是开头的 C1、Q1。点一次“反转顺序”，末次覆盖从 UNKNOWN 变成 PAID，两次合并的末行都是 PAID。再追加“最终拒绝”和“退款成功”，观察人工复核是否保留。两套前端都在切换序列时取消上一次请求，避免旧回放覆盖新画面。

本次 11 个后端测试通过，Vue 和 React 都通过类型检查与构建。想检验测试能否抓到错误，可以在本地把 merge 方法体临时换成 `return incoming;`，运行 mvn test，查看排列测试报出的反例。

回到客服最初的问题。如果手里只有 C1 和 Q1，答复可以具体到“通道已确认 R-731 退款 299 元，实际到账时间以收款方为准”。一旦出现互相矛盾的两份终态凭据，界面应提示“通道结果不一致，已暂停自动处理，请核对原单”。这两种情况下，Agent 都没有再次发起退款的依据。

[完整工程与复现实验](https://github.com/zhoubiao188/ai-agent-lab/tree/main/day18-evidence)

本文使用 AI 辅助撰写，实验结果来自本地模拟回放。
