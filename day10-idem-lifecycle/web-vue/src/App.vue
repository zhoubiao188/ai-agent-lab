<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api, type BenchRow, type KeyRow, type Ledger, type State } from './api'

const state = ref<State | null>(null)
const ledger = ref<Ledger | null>(null)
const outcome = ref<string>('')
const bench = ref<BenchRow[]>([])
const keys = ref<KeyRow[]>([])
const busy = ref(false)
const orderId = ref('O-1001')

async function refreshState() {
  state.value = await api.state()
}

async function run(fn: () => Promise<void>) {
  busy.value = true
  try {
    await fn()
  } catch (e) {
    outcome.value = String(e)
  } finally {
    busy.value = false
    await refreshState()
  }
}

const createOrder = () =>
  run(async () => {
    ledger.value = await api.createOrder(orderId.value, '19.90')
    outcome.value = '建单完成,状态 CREATED'
  })

const pay = () =>
  run(async () => {
    const r = await api.charge('k-' + orderId.value, orderId.value, '19.90')
    ledger.value = r.ledger
    outcome.value = `HTTP ${r.code} · ${r.note} · applied=${r.applied}\n${r.body}`
  })

const advance = (hours: number) =>
  run(async () => {
    const r = await api.advance(hours)
    ledger.value = await api.ledger(orderId.value)
    outcome.value = `时钟 +${hours}h,清扫结果: ${JSON.stringify(r)}`
  })

onMounted(async () => {
  await refreshState()
  bench.value = await api.lifecycle()
  keys.value = await api.keys()
})

function bad(n: number) {
  return n > 0 ? 'bad' : ''
}
function good(n: number) {
  return n === 0 ? 'good' : 'bad'
}
</script>

<template>
  <div class="wrap">
    <h1>幂等键的生命周期</h1>
    <div class="sub">
      同一个键,在 24 小时内是"重放",超过 24 小时就是"又扣一笔"。下面这个面板可以手动把时钟推过去。
    </div>

    <div class="panel">
      <h2>当前策略</h2>
      <div class="chips" v-if="state">
        <span class="chip">{{ state.policy }}</span>
        <span class="chip">热 {{ state.hotTtlHours }}h</span>
        <span class="chip">冷 {{ state.archiveDays }}d</span>
        <span class="chip">到期动作 {{ state.onExpiry }}</span>
        <span class="chip">热表 {{ state.hotRows }} 行</span>
        <span class="chip">冷表 {{ state.archiveRows }} 行</span>
      </div>

      <div class="row">
        <button class="primary" @click="createOrder" :disabled="busy">建单</button>
        <button class="primary" @click="pay" :disabled="busy">支付(同键)</button>
        <button @click="advance(1)" :disabled="busy">时钟 +1h</button>
        <button @click="advance(25)" :disabled="busy">时钟 +25h(键过期)</button>
        <button class="warn" @click="advance(91 * 24)" :disabled="busy">时钟 +91 天</button>
      </div>

      <div class="cards" v-if="ledger">
        <div class="card">
          <div class="k">订单状态</div>
          <div class="v">{{ ledger.status }}</div>
        </div>
        <div class="card">
          <div class="k">账本笔数</div>
          <div class="v" :class="ledger.chargeRows > 1 ? 'risk' : 'safe'">{{ ledger.chargeRows }}</div>
        </div>
        <div class="card">
          <div class="k">通知条数</div>
          <div class="v" :class="ledger.notifyCount > 1 ? 'risk' : ''">{{ ledger.notifyCount }}</div>
        </div>
        <div class="card">
          <div class="k">实际扣款</div>
          <div class="v">{{ ledger.chargedAmount ?? '—' }}</div>
        </div>
      </div>

      <pre v-if="outcome" style="margin-top: 14px">{{ outcome }}</pre>
      <div class="note">
        试试这个顺序:建单 → 支付 → 「时钟 +25h」→ 再点一次「支付」。同一个键,第二次返回的是
        <code>durable:true</code> 的归档重放,钱不会多。把策略换成"硬删"再看,就是两笔。
      </div>
    </div>

    <div class="panel">
      <h2>保留策略 × 重试剧本(120 单 / 720 次调用)</h2>
      <div class="table-scroll">
        <table>
          <thead>
            <tr>
              <th>配置</th>
              <th>剧本</th>
              <th>尝试</th>
              <th>执行</th>
              <th>重复单</th>
              <th>重复钱</th>
              <th>漂移</th>
              <th>中间态</th>
              <th>热峰</th>
              <th>冷表</th>
              <th>p95/ms</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in bench" :key="r.config + r.scenario">
              <td>{{ r.config }}</td>
              <td>{{ r.scenario }}</td>
              <td>{{ r.attempts }}</td>
              <td>{{ r.executions }}</td>
              <td :class="bad(r.duplicateOrders)">{{ r.duplicateOrders }}</td>
              <td :class="bad(r.duplicateMoney)">{{ r.duplicateMoney }}</td>
              <td :class="bad(r.drift)">{{ r.drift }}</td>
              <td :class="bad(r.stuck)">{{ r.stuck }}</td>
              <td>{{ r.hotPeak }}</td>
              <td>{{ r.archiveRows }}</td>
              <td>{{ r.p95Ms.toFixed(2) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="note">
        重复钱只在"钱出去了、单没改"的中间态上出现。中间态那一列在 L4/L5 里不为零,意思是:
        幂等键只管"不重复扣",不管"这单到底付没付成"。
      </div>
    </div>

    <div class="panel">
      <h2>键策略 × 失败模式(200 个意图 / 600 次调用)</h2>
      <div class="table-scroll">
        <table>
          <thead>
            <tr>
              <th>键策略</th>
              <th>多扣</th>
              <th>重规划</th>
              <th>重建单</th>
              <th>误杀</th>
              <th>答错</th>
              <th>正确拒</th>
              <th>422</th>
              <th>双通知</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in keys" :key="r.strategy">
              <td>{{ r.strategy }}</td>
              <td :class="bad(r.overCharged)">{{ r.overCharged }}</td>
              <td :class="bad(r.dupFromReplan)">{{ r.dupFromReplan }}</td>
              <td :class="bad(r.dupFromRecreate)">{{ r.dupFromRecreate }}</td>
              <td :class="bad(r.falseReject)">{{ r.falseReject }}</td>
              <td :class="bad(r.wrongAmount)">{{ r.wrongAmount }}</td>
              <td>{{ r.correctedRejected }}</td>
              <td>{{ r.blocked422 }}</td>
              <td :class="bad(r.doubleNotify)">{{ r.doubleNotify }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="note">
        客户端 UUID 只在"客户端自己重建了意图"时失手;服务端建单派生在重规划重建单时也会;
        内容哈希一笔不多扣,但把真实复购杀掉了;Agent 步骤键在重规划时最脆。
      </div>
    </div>
  </div>
</template>
