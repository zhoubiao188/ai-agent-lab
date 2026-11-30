# Day 08 · 审批通过之后的失败:补偿、对账、以及"钱出去了订单没改"

Day07 解决了"不许自己动"。这一篇解决它后面那半句:**动了之后坏了怎么办。**

一笔 299 元的退款,审批人点了通过。执行到第三步,扣款成功;第四步改订单状态,超时。
系统报"执行失败",用户看到的还是"已付款",钱已经到账了。

三个看板全绿:接口成功率 100%,P95 在预算内,零 5xx。它"成功"地执行了一半。

## 这一篇做四件事

1. **把失败分成三种,不是两种**:明确失败、不确定、成功。超时不是失败。
2. **逆序补偿,但补偿本身也要幂等、也会失败**:失败进死信,不许假装撤干净。
3. **写前意图**:先记"我要做什么",再去做;否则"钱出去了"这件事系统根本不知道。
4. **对账兜底,但只修能幂等修的**:补记录、补状态,不动钱。

## 六步链路与四种故障

```
S1 createOrder    可补偿(cancelOrder)
S2 reserveStock   可补偿(releaseStock)
S3 charge         可补偿(refund)   ← 动钱
S4 markPaid       可补偿(markPending)
S5 ship           不可逆           ← 补偿边界
S6 notify         不可逆
```

| 故障 | 动作发生了吗 | 调用方看到 |
|---|---|---|
| FAIL_BEFORE | 没有 | 503 |
| FAIL_AFTER | 发生了 | 502 |
| TIMEOUT_AFTER | 发生了 | 超时 |
| TIMEOUT_BEFORE | 没有 | 超时 |

后两种在调用方看来一模一样。这就是"把超时当失败"会多退钱的原因。

## 实测(200 笔订单 × 5 种配置,固定 seed)

| 配置 | 走完全程 | 对账差异 | 净差额 | 钱货说反 | 卡在中间态 | 需人工 | 调用次数 |
|---|---|---|---|---|---|---|---|
| C0 裸执行 | 118 | 32 | 3528.00 | 0 | 41 | 0 | 939 |
| C1 +重试 | 145 | 21 | 2385.00 | 0 | 23 | 0 | 1101 |
| C2 +写前意图 +对账自愈 | 145 | 21 | 0.00 | 0 | 23 | 0 | 1114 |
| C3 +逆序补偿(超时当失败) | 145 | 8 | 0.00 | 8 | 6 | 32 | 1227 |
| C4 超时挂起 + 补偿 + 对账 | 145 | 16 | 0.00 | 3 | 15 | 10 | 1149 |

三个最值得看的数字:

- **C0 的"需人工 = 0"不是好消息**,是没有人工队列。41 单卡在中间态,没人知道。
- **C2 的账是平的,但 23 单停在"钱收了货没发"**。对账能把账对齐,不能把交易退回去。
- **C3 的中间态最少(6),代价是 8 单钱货说反 + 32 单人工**。多出来的都是"超时当失败"退出去的空账。

## 复现

```bash
mvn test                       # 23 个用例,含 200×5 的评测
mvn -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar
java -jar gateway/target/gateway-1.0.0.jar

cd web-vue && npm i && npm run dev      # 5173
cd web-react && npm i && npm run dev    # 5174
```

接口:

```
POST /api/run       {config, faultStep, faultMode, amount}
POST /api/reconcile
POST /api/heal
POST /api/bench?sagas=200
POST /api/reset
```

## 目录

```
settlement-core/    与框架无关:SagaExecutor / SagaJournal / Reconciler / Healer
agent-service/      六步链路、仿真支付网关、故障注入、200×5 评测
gateway/            Spring Cloud Gateway + TraceId
web-vue/ web-react/ 时间线、日志流、对账差异表、评测面板
```

## 一句话结论

补偿负责"把业务退回去",对账负责"把钱找回来"。两者都不能代替对方,
也都不能代替一个有人认领的人工队列。
