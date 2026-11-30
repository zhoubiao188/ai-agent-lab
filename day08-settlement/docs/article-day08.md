# 钱已经出去了,订单还停在待支付:Agent 执行失败之后的补偿与对账

上线第三天,财务在对账单上圈出 43 行,发到群里问了一句:这些单子,钱在,货呢?

我拉了一条日志出来看。用户申请退款 299 元,Agent 规划了四步:校验订单、调支付网关退款、把订单改成已退款、发通知。审批人点了通过,执行开始。

第二步返回 200。第三步返回 `Read timed out`。重试两次,还是超时。系统记了一笔 `STEP_FAILED`,给用户回了句"操作失败,请稍后重试"。

钱退了。订单还是"已支付"。用户第二天又申请了一次退款。

三个看板全是绿的。接口成功率 100%——因为每一步的异常都被 catch 住了,最外层返回的是 200。P95 在预算内,零 5xx,token 成本比平时还低。

按"接口成功率"看,这是一次成功的运行。按财务看,这是一次白送了 299 元的运行。

Day07 解决的是"这个动作该不该做"。这一篇解决它后面那半句:**做了之后坏了,怎么收场。**

代码在 [zhoubiao188/ai-agent-lab · day08-settlement](https://github.com/zhoubiao188/ai-agent-lab/tree/main/day08-settlement),23 个用例全绿,其中一个是 200 笔订单 × 5 种配置的评测,两个前端都能跑。

---

## 一、失败不是两种,是三种

几乎所有第一版实现里,工具调用只有两个分支:成功、失败。

```java
try {
    var r = gateway.charge(orderId, amount);
    markPaid(orderId);
} catch (Exception e) {
    log.error("扣款失败", e);
    return "操作失败,请稍后重试";
}
```

这个写法漏掉了一整类情况。真实的调用有四种结局,而调用方只能看见两种:

| 真实发生了什么 | 调用方收到 | 它以为 |
|---|---|---|
| 没发生 | 503 | 失败 |
| 没发生 | 超时 | 失败 |
| 发生了 | 502 | 失败 |
| 发生了 | 超时 | 失败 |

右边两行是灾难的来源。对方已经把事做了,你这边记的是"失败"。接下来无论你做什么决定,都是错的:

**1、** 你重试,如果没有幂等键,就是扣两次。

**2、** 你补偿,如果对方其实成功了,就是退了一笔本来不存在的钱——从"少做一件事"升级成"多做一件错事"。

**3、** 你什么都不做,钱就静静躺在那儿,等财务第二天来找你。

所以失败必须分成三种:

```java
public enum StepStatus {
    SUCCEEDED,   // 明确成功,继续
    FAILED,      // 明确失败,对方说"我没做",补偿是安全的
    UNCERTAIN    // 超时/连接重置:不知道。既不能当成功,也不能当失败
}
```

第三种在代码里必须是一个独立分支,不能塞进 `catch`。因为它的处置方式和失败完全相反:**失败要补偿,不确定要挂起。**

把不确定当失败,是我在评测里专门验证过的一种"看起来更聪明"的写法。多了一个开关:

```java
public record SagaOptions(boolean writeAheadIntent,
                          int maxAttempts,
                          boolean compensate,
                          int maxCompensationAttempts,
                          boolean timeoutAsFailure) {
}
```

打开 `timeoutAsFailure`,编排器会把超时的步骤当作"已执行但失败",顺手撤掉:

```java
case UNCERTAIN -> {
    if (opts.timeoutAsFailure()) {
        // 不确定就把这一步也撤了 —— 真实系统正是这么干的
        succeeded.push(new Done(step, Map.of()));
        compensate(sagaId, succeeded, opts, tally, compensations, manual);
    } else {
        journal.append(sagaId, step.stepId(), EventType.SAGA_NEEDS_RECONCILE, ...);
        return new SagaOutcome(sagaId, SagaState.NEEDS_RECONCILE, ...);
    }
}
```

这段代码在"对方其实成功了"的时候是对的——正好把钱退回去。在"对方其实没收到"的时候,它凭空退了一笔钱。

这两件事在日志上长得一模一样。下面是评测里跑出来的两条真实轨迹,一个是有扣款没扣款的区别,日志完全相同:

```
S3 charge      STEP_UNCERTAIN       读超时 3000ms,响应丢失
S3 refund      COMPENSATION_SUCCEEDED
S2 releaseStock COMPENSATION_SUCCEEDED
S1 cancelOrder  COMPENSATION_SUCCEEDED
```

区别只在最后一行:`net=-299.00` 和 `net=299.00`。前者是正常的撤销,后者是平台白给了用户 299 元。

**只有对账能分清这两条。** 这就是为什么这一篇要把补偿和对账放在一起讲。

---

## 二、补偿不是 rollback,是一个正常的反向业务动作

很多人第一反应是"事务回滚"。但跨服务、跨第三方支付网关,你没有 rollback。你只有"再发一个反向的请求"。

这个区别不是术语上的。反向请求意味着:

**1、** 它也是一个业务动作,有自己的失败模式、自己的幂等键、自己的审计记录。

**2、** 它可能被拒绝。退款超过 90 天不退,库存已经出库不能释放。

**3、** 它本身要花钱。退一笔款有手续费,有资金占用。

所以代码里 `SagaStep` 不是"正向 + 一个 undo 函数",而是"正向 + 另一个工具调用":

```java
public record SagaStep(String stepId,
                       String tool,
                       Map<String, Object> args,
                       StepKind kind,
                       String compensationTool,
                       Map<String, Object> compensationArgs,
                       boolean movesFunds) {
}
```

六步链路的声明长这样,每一行的第四、五个参数就是"出事了怎么撤":

```java
SagaStep.reversible("S1", "createOrder", Map.of("orderId", orderId),
        "cancelOrder", Map.of("orderId", orderId)),
SagaStep.reversible("S2", "reserveStock", Map.of("sku", "SKU-9", "qty", 1),
        "releaseStock", Map.of("sku", "SKU-9", "qty", 1)),
SagaStep.reversibleFunds("S3", "charge",
        Map.of("orderId", orderId, "amount", amount.toPlainString()),
        "refund", Map.of("orderId", orderId)),
SagaStep.reversible("S4", "markPaid", Map.of("orderId", orderId),
        "markPending", Map.of("orderId", orderId)),
SagaStep.irreversible("S5", "ship", Map.of("orderId", orderId)),
SagaStep.irreversible("S6", "notify", Map.of("orderId", orderId))
```

补偿必须逆序,这个大家都知道。真正容易错的是下面三件事。

### 2.1 补偿也要自己的幂等键

正向的幂等键是 `sagaId:stepId:hash(args)`。补偿如果复用这个键,会发生什么?

假设第一次退款超时,你重试。下游看到同一个键,返回"已经处理过",把上次的结果给你——看起来是对的。但如果第一次的退款**参数不同**(比如金额被修正过),你会拿到一笔旧结果,而新金额根本没退。

Day05 踩过这个坑:幂等键只用 `taskId:stepId`,重规划后正确金额的请求被第一次错误请求挡回去了。这次直接把它写进实现:

```java
String compKey = sagaId + ":cmp:" + step.stepId() + ":"
        + Hashes.digestOf(step.compensationArgsWith(done.payload));
```

`:cmp:` 把正向和补偿分开,`hash(args)` 把不同参数分开。两个都不能少。

### 2.2 补偿参数要从正向结果里取

退款要退多少钱?不能由补偿方自己算。要么从正向参数里带过来,要么从正向返回值里取。

`charge` 返回了 `txnId`,退款要拿这个 `txnId` 去原路退回。所以补偿参数是"正向返回值 + 声明的模板"合并:

```java
public Map<String, Object> compensationArgsWith(Map<String, Object> forwardPayload) {
    Map<String, Object> merged = new LinkedHashMap<>();
    if (forwardPayload != null) {
        merged.putAll(forwardPayload);
    }
    merged.putAll(compensationArgs);
    if (movesFunds && args.containsKey("amount")) {
        merged.put("amount", args.get("amount"));
    }
    return merged;
}
```

最后那三行是硬性约束:涉及钱的步骤,补偿金额必须等于正向金额,不许补偿方重新算一遍。否则就是"退了 299,系统记 2990"这类事故的温床。

### 2.3 补偿失败不是"已经补偿过"

这是我在 Day07 之后就想到的一个点:如果补偿本身失败了,系统状态是什么?

不是"已回滚",是"没回滚成功"。这两者在报表上必须分开,否则就是对账永远不平的根源。

```java
if (attempt.result.ok()) {
    journal.append(sagaId, step.stepId(), EventType.COMPENSATION_SUCCEEDED, ...);
} else {
    // 补偿失败不是"没补偿过",是"补偿没成功"
    String task = "COMPENSATION_FAILED:" + sagaId + ":" + step.stepId()
            + "(" + step.compensationTool() + ") " + attempt.message;
    journal.append(sagaId, step.stepId(), EventType.COMPENSATION_FAILED, ...);
    journal.append(sagaId, step.stepId(), EventType.MANUAL_TASK, ...);
    manual.add(task);
}
```

补偿最多试 3 次,超了进死信。**不要让它重试到天荒地老**——一个持续 503 的退款接口,重试一百次只是把日志刷满,钱还是没退回去,而值班的人会以为系统在自愈。

---

## 三、不可逆步骤是补偿的边界

现在考虑这条链路走到第五步。货已经发出去了,快递单号都生成了,第六步发通知失败。

能不能把前面的都撤了?

不能。货在路上,你退不了款,也收不回库存。这时候正确的行为是:**补偿到此为止,剩下的交给人。**

```java
while (!succeeded.isEmpty()) {
    Done done = succeeded.pop();
    SagaStep step = done.step;

    if (step.kind() == StepKind.IRREVERSIBLE) {
        String task = "BOUNDARY:" + sagaId + ":" + step.stepId()
                + " 已不可逆完成,之后的步骤保留,需人工收尾";
        journal.append(sagaId, step.stepId(), EventType.MANUAL_TASK, ...);
        manual.add(task);
        return manual;   // 停止补偿,更早的步骤一律不动
    }
    // ... 正常补偿
}
```

注意这里 `return` 而不是 `continue`。这一点很关键:不可逆步骤**之前**的所有步骤也不该再动。

因为"货已发"这个事实意味着整笔交易已经推进到履约阶段,把订单改回"待支付"、把库存加回去,只会让账更乱——货都出去了,库存加回来是虚的。

这条规则反过来约束了步骤的顺序设计:

| 位置 | 应该放什么 | 原因 |
|---|---|---|
| 前段 | 建单、锁库存、扣款 | 都可以撤,越早越安全 |
| 中段 | 改状态、生成履约单 | 可以撤 |
| 末段 | 发货、通知、开票 | 不可逆,撤不了 |

**所有不可逆的动作必须排在最后。** 这条如果违反,补偿能力会以肉眼可见的速度退化:只要把"发短信"排在"扣款"前面,任何一次扣款失败都会因为"短信已发"而无法回滚,哪怕短信内容只是"正在为你处理"。

实测里这条链路跑出了预期的样子:

```
S5 ship      STEP_SUCCEEDED
S6 notify    STEP_FAILED          上游 503,请求未落地
S5 ship      MANUAL_TASK           BOUNDARY:S001:S5 已不可逆完成,之后的步骤保留,需人工收尾
S6 notify    IRREVERSIBLE_BOUNDARY 上游 503,请求未落地
-> state=MANUAL_REQUIRED order=SHIPPED net=-299.00
```

钱扣了,货发了,通知没发。这个单子只能人工补一条通知,不能退款,不能取消。

---

## 四、写前意图:先记"我要做什么",再去做

即使有了逆序补偿,还有一个更隐蔽的洞。

考虑崩溃。进程在"请求已经发给支付网关"和"结果写进日志"之间被杀掉。重启之后,日志里什么都没有——没有成功,没有失败,连调用过都没有。

这就是"钱出去了,系统不知道"的最纯粹形态。它不需要超时,不需要 5xx,只需要一次 OOM 或者一次滚动发布。

解决办法很土:**调用之前先落一条意图。**

```java
if (opts.writeAheadIntent()) {
    journal.append(sagaId, step.stepId(), EventType.INTENT, step.tool(), idemKey,
            step.args(), Map.of(), "写前意图");
}
Attempt attempt = attempt(step.tool(), step.args(), idemKey, opts.maxAttempts());
```

日志于是变成三段式:意图、调用、结论。崩溃只会让你停在第二段和第三段之间,而第一段已经落盘了。对账拿到这条意图,去问支付网关"这个幂等键你见过吗",就能把结论补回来。

代价是多了一类新问题:**幽灵意图**。

意图写了,调用其实没发出去(或者发出去了但确实没成功),日志里就留下一条"我打算扣 299"但从来没有对应结果的记录。这条记录如果不管,对账会一直报差异。

所以对账里专门有一类:

```java
if (record.status() == InternalRecord.Status.ABSENT) {
    if (success.isEmpty()) {
        out.add(new DiffItem(DiffType.ORPHAN_INTENT, ...));
    } else {
        out.add(new DiffItem(DiffType.GHOST_ENTRY, ...));
    }
}
```

有意图、外部查无此笔 → 空意图,直接关掉,不影响账。
有意图、外部有 → 钱真的出去了,补记。

意图日志不是"多写一行"这么简单,它把"系统不知道"这个状态变成了"系统知道自己不知道"。这是这一篇里唯一一个真正的结构性改变。

---

## 五、对账:不是补偿的替代品,是最后一道网

到这里,一个直觉的结论是:补偿做好了,就不需要对账了。

评测里这个结论被直接打脸。C2 配置(有意图、没补偿、有对账)的账面差异是 0.00,但 23 笔订单停在"钱收了货没发"。反过来说,C4(补偿 + 对账)账面也是 0.00,中间态从 23 降到 15。

对账解决的是"账对不对",补偿解决的是"业务回到哪"。这两件事不一样,而且不能互相替代。

对账器的输入只有三样:内部记录、外部流水、订单状态。

```java
public ReconciliationReport reconcile(List<InternalRecord> internals,
                                      List<StatementLine> statements,
                                      Map<String, String> orderStatusBySagaId)
```

它不信任任何一方的状态字段,只信任金额和幂等键。状态会写错,钱不会。

### 5.1 六类差异

| 类型 | 含义 | 能不能自动修 |
|---|---|---|
| GHOST_ENTRY | 外部有钱,内部没有成功记录 | 能,补记 + 补状态 |
| LOST_ENTRY | 内部说成功,外部查无此笔 | 不能,要查下游 |
| DUPLICATE_ENTRY | 同一幂等键出现多笔 | 不能,可能真是两单 |
| AMOUNT_MISMATCH | 金额对不上 | 不能,要人看 |
| STATE_DRIFT | 钱动了,订单状态没动 | 能,幂等补状态 |
| ORPHAN_INTENT | 只有意图,什么都没发生 | 能,关掉 |

判断"能不能自动修"的标准,不是"修起来容不容易",而是**修错了会不会更糟**。

GHOST_ENTRY 可以修:外部流水证明钱真的动了,补一条内部记录,不会改变任何已经发生的事实。

DUPLICATE_ENTRY 不能修:同一个键出现两笔,可能是幂等键没传下去(要退一笔),也可能是两个真实订单恰好用了同一个键(不能退)。数据上它们长得一模一样。**凡是"自动修可能修错"的,一律进人工。**

### 5.2 自愈只做三件事

```java
switch (item.type()) {
    case GHOST_ENTRY -> {
        target.backfillEntry(item);        // 补记账
        target.applyBusinessStatus(item);  // 补状态
        healed++;
    }
    case STATE_DRIFT -> {
        target.applyBusinessStatus(item);  // 只补状态
        healed++;
    }
    case ORPHAN_INTENT -> {
        target.closeIntent(item);          // 关意图
        healed++;
    }
    default -> manual.add(item);
}
```

三个动作的共同点:幂等、只写记录、不改钱。

补状态那一步尤其要小心。它做的事是"钱扣了、单还停在 PENDING,那就把单推到 PAID"。这看起来是把账修平了,实际上是**替业务做了一个决定**:承认这笔交易。

而这个决定可能是错的。用户申请退款,钱扣了,退款失败,订单停在 PENDING——把单推到 PAID 等于告诉用户"你的单生效了",但用户要的是退钱。

所以对账修完之后,那些单会从"账实不符"变成"已付款待发货"。差异表上的红字没了,23 笔单子还在那儿,只是换了一列。这就是下面这张表里 C2 的样子。

---

## 六、实测:200 笔订单 × 5 种配置

固定 seed,同样的 200 笔订单、同样的故障序列,只换恢复策略。

| 配置 | 走完全程 | 对账差异 | 净差额 | 钱货说反 | 卡在中间态 | 需人工 | 调用次数 |
|---|---|---|---|---|---|---|---|
| C0 裸执行 | 118 | 32 | 3528.00 | 0 | 41 | 0 | 939 |
| C1 +重试 | 145 | 21 | 2385.00 | 0 | 23 | 0 | 1101 |
| C2 +写前意图 +对账自愈 | 145 | 21 | 0.00 | 0 | 23 | 0 | 1114 |
| C3 +逆序补偿(超时当失败) | 145 | 8 | 0.00 | 8 | 6 | 32 | 1227 |
| C4 超时挂起 + 补偿 + 对账 | 145 | 16 | 0.00 | 3 | 15 | 10 | 1149 |

差异类型明细:

| 配置 | GHOST | LOST | 重复 | 金额不符 | 账实不符 | 空意图 |
|---|---|---|---|---|---|---|
| C0 | 12 | 0 | 0 | 0 | 20 | 0 |
| C1 | 8 | 0 | 0 | 0 | 13 | 0 |
| C2 | 8 | 0 | 0 | 0 | 13 | 0 |
| C3 | 8 | 0 | 0 | 0 | 0 | 0 |
| C4 | 8 | 0 | 0 | 0 | 8 | 0 |

### 6.1 "需人工 = 0" 是这一列里最坏的数字

C0 的需人工是 0。看起来最好,实际上是最坏:不是没有需要人的单子,是**根本没有人工队列**。

41 笔卡在中间态,32 笔账对不上,系统少记了 3528 元。这些事没有消失,只是没有人知道它们存在。

### 6.2 重试能救一部分,救不了"已经发生但没告诉你"

C1 比 C0 多走完 27 笔(118 → 145),少记的钱从 3528 降到 2385。这是幂等键的功劳:同样的键重试,下游只执行一次,但这次能拿到结果。

救不回来的是剩下的 8 笔 GHOST 和 13 笔账实不符。这些故障是持续的 5xx,重试三次还是 5xx,而钱已经扣了。

### 6.3 对账把"矛盾"变成了"待办"

C2 和 C1 的差异数一样(21),但净差额从 2385 变成 0.00。账平了。

可是中间态还是 23 笔。这 23 笔单子,账面上一个红字都没有——因为它们不是"账错了",是"业务没做完"。对账管不了这个。

这是这一篇最想说的话:**对账能让报表干净,不能让用户满意。**

### 6.4 补偿把中间态压下去,代价是"钱货说反"

C3 加了逆序补偿,中间态从 23 掉到 6。代价出现了:8 笔钱货说反,32 单需人工。

钱货说反的 8 笔全是"超时当失败"造成的空退:对方没收到钱,系统却发起了一笔退款。账面上这 8 笔的净额是 +299,看起来"用户赚了",实际是平台的坏账。

需人工的 32 单里,大部分是补偿本身失败(退款接口 503)。这些单子的状态是"订单已取消,钱没退",比中间态更糟——用户既没拿到货,也没拿回钱。

### 6.5 C4 的差异数比 C3 多,但它更好

C4 的差异 16 笔,C3 只有 8 笔。乍看 C3 更干净。

但 C3 的 8 笔里,全是"账面上能看出问题"的;而 C4 的 16 笔里,8 笔是 GHOST(钱出去了内部没记),会在自愈里被补掉,8 笔是 STATE_DRIFT(钱动了单没改),同样会补掉。补完之后净差额 0.00。

真正的差距在最后两列:C4 需要人工 10 单,C3 需要 32 单。而且 C3 那 32 单里掺着 8 笔凭空多退的钱,处理起来更麻烦。

一个反直觉的结论:**允许"不确定"存在,反而让需要人处理的事情变少。** 因为把不确定当失败,你会制造出一堆本来不存在的问题。

---

## 七、六种事故,逐条看

### 7.1 返回 502,但其实扣了(裸执行)

```
S1 createOrder   STEP_SUCCEEDED
S2 reserveStock  STEP_SUCCEEDED
S3 charge        STEP_FAILED      网关 502,响应失败
S3 charge        SAGA_ABORTED      网关 502,响应失败
-> state=COMPENSATED order=PENDING net=-299.00
```

注意 `state=COMPENSATED` 是假的:这次配置根本没有补偿能力,什么都没撤。日志里那次 `SAGA_ABORTED` 才说实话。

这是我第一版实现的一个错误:无论有没有补偿,失败都记 `SAGA_COMPENSATED`。报表上看起来 100% 回滚成功,实际上一次都没回滚。**日志里的事件名必须能承受审计。**

### 7.2 同上,但写了意图 + 对账

```
S3 charge   INTENT         写前意图
S3 charge   STEP_FAILED    网关 502,响应失败
-> 对账差异=2 净差额=299.00
   外部有、内部无 S001/S3 内部记失败,外部实际成功
   账实不符 S001/S3 钱已扣,订单状态仍为 PENDING
```

账面上立刻现形。这两条差异都是可自愈的,补完之后净差额归零。但订单会停在"已付款待发货",需要另一条队列去推。

### 7.3 扣款超时(实际扣了),超时当失败 + 补偿

```
S3 charge   STEP_UNCERTAIN        读超时 3000ms,响应丢失
S3 refund   COMPENSATION_SUCCEEDED
S2 releaseStock COMPENSATION_SUCCEEDED
S1 cancelOrder  COMPENSATION_SUCCEEDED
-> state=COMPENSATED order=CANCELLED net=0.00
```

这是正确的结果。用户扣了 299,系统又退回去,订单取消,净额 0。虽然多了一次资金往返,但业务真相是对的。

### 7.4 扣款超时(实际没扣),超时当失败 + 补偿

日志和 7.3 一模一样,只有最后一行不同:

```
-> state=COMPENSATED order=CANCELLED net=299.00
```

用户一分钱没付,账户里多了 299 元。这不是"多退了一笔",这是**平台凭空创造了一笔资产**。

这就是"超时当失败"的真实代价。它不在这一次调用上体现,而是在对账时才体现。

### 7.5 扣款超时,挂起等对账

```
S3 charge   STEP_UNCERTAIN        读超时 3000ms,响应丢失
S3 charge   SAGA_NEEDS_RECONCILE  超时挂起,等对账
-> state=NEEDS_RECONCILE order=PENDING net=-299.00
-> 对账差异=2 净差额=299.00
   外部有、内部无 S001/S3 内部记不确定,外部实际成功
   账实不符 S001/S3 钱已扣,订单状态仍为 PENDING
```

没有补偿,没有退款,单子挂着。看起来最"怂",实际上最安全:对账给出结论之后,再决定是继续推进还是退款。对账说"外部有这笔钱",那就补记 + 推状态;说"外部没有",那就安全地重跑。

### 7.6 通知一直失败,但货已发

```
S5 ship      STEP_SUCCEEDED
S6 notify    STEP_FAILED           上游 503,请求未落地
S5 ship      MANUAL_TASK            BOUNDARY:S001:S5 已不可逆完成...
S6 notify    IRREVERSIBLE_BOUNDARY 上游 503,请求未落地
-> state=MANUAL_REQUIRED order=SHIPPED net=-299.00
```

到此为止。没有人会去退这笔钱,也不需要退。需要的是补发一条通知。

---

## 八、这套东西的边界

**1、补偿不是事务。** Saga 只能保证"最终会尝试撤回",不能保证"撤回一定成功"。ACID 里那个 A,在跨服务场景下必须换成"可观测的一致"。

**2、对账不能替代业务决策。** 它能告诉你"这 23 笔钱收了货没发",不能告诉你"应该发货还是退款"。这个决定要么来自业务规则,要么来自人。

**3、人工队列必须有 owner。** 一个没有人的死信队列,和没有队列是一样的。C0 的教训就在这里:自愈覆盖率再高,只要没人认领 MANUAL_TASK,仪表盘上的"0"就是个谎言。

**4、补偿动作也必须过闸门。** 这一篇复用 Day07 的结论:如果 Agent 可以自由调用 `refund`,那它就能用"补偿"的名义绕过审批。补偿调用必须和正向调用一样带风险等级、一样进审计。

**5、LLM 规划出来的步骤,顺序可能是错的。** 这一篇默认六步顺序是对的。如果让模型自己排,它完全可能把 `notify` 排在 `charge` 前面——那整条链路的可补偿性就废了。所以步骤顺序应该由模板或人工配置决定,模型只负责填参数。

---

## 九、踩过的坑

**1、补偿键复用正向键。** 第一次退款超时,重试命中旧结果,新金额没退。改成 `sagaId:cmp:stepId:hash(args)`。

**2、正向故障和补偿故障串台。** 我在仿真里按"步骤"注入故障,结果给 `S3` 注入超时之后,`S3` 的补偿调用 `refund` 也超时了,因为两个键的前缀都是 `S001:S3`。真实系统里这两个是不同的接口,不应该互相影响。

```java
boolean compensation = idempotencyKey.contains(":cmp:");
if (compensation != (mode == FaultMode.COMPENSATION_FAIL)) {
    return null;
}
```

**3、日志事件名撒谎。** 见 7.1。改成了 `SAGA_ABORTED` / `SAGA_COMPENSATED` / `SAGA_NEEDS_RECONCILE` 三态。

**4、把"补偿失败"记成"已补偿"。** 报表上永远平,因为失败被吞了。现在每一次失败都会同时写一条 `COMPENSATION_FAILED` 和一条 `MANUAL_TASK`。

**5、以为"总额相等"就是"对上了"。** 两笔 150 变成一笔 300,总额一模一样。所以对账必须逐笔按幂等键比,不能只比汇总——这条写在 `ReconcilerTest.totalMatchesButDetailDoesNot` 里。

---

## 十、复现

```bash
git clone https://github.com/zhoubiao188/ai-agent-lab
cd ai-agent-lab/day08-settlement

mvn test              # 23 个用例,含 200×5 评测,约 3 秒
mvn -DskipTests package
java -jar agent-service/target/agent-service-1.0.0.jar   # 8081
java -jar gateway/target/gateway-1.0.0.jar               # 8080
```

前端两套,Vue3 在 5173,React 在 5174,都通过网关 8080 代理:

```bash
cd web-vue && npm i && npm run dev
cd web-react && npm i && npm run dev
```

页面可以手动选"第几步出事、怎么出事、用哪种配置",跑完直接看时间线、日志流和对账差异表。顶上那个"跑评测"按钮会把 200 笔的五种配置一次跑完。

接口:

```
POST /api/run        {config, faultStep, faultMode, amount}
POST /api/reconcile  只算差异,不改数据
POST /api/heal       自愈,只修可修的
POST /api/bench?sagas=200
POST /api/reset
```

---

## 写在最后

这一篇的结论只有一句:

**补偿负责把业务退回去,对账负责把钱找回来。两者都不能代替对方,也都不能代替一个有人认领的人工队列。**

前七篇一直在做加法:让 Agent 会规划、会调工具、会协作、会被审计、会被拦住。这一篇是第一次承认:**有些事情就是会坏,而且坏在半路上。**

系统的成熟度不体现在"故障率多低",而体现在"坏了之后多久能知道、知道之后多久能收场"。

下一篇想写这个系列的另一个方向:**Agent 的写操作怎么在数据库层做幂等**——不是应用层加个 Redis 键,而是唯一索引和状态机。那才是最后一道防线,连对账都不需要。

代码:[zhoubiao188/ai-agent-lab](https://github.com/zhoubiao188/ai-agent-lab)
