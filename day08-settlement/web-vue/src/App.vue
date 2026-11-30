<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { post, api, type BenchView, type ReconcileView, type RunView } from './api'
import Timeline from './components/Timeline.vue'
import ReconcilePanel from './components/ReconcilePanel.vue'
import BenchPanel from './components/BenchPanel.vue'

const configs = [
  { id: 'C0', label: 'C0 裸执行(无意图/无重试/无补偿)' },
  { id: 'C1', label: 'C1 +重试' },
  { id: 'C2', label: 'C2 +写前意图 +对账自愈' },
  { id: 'C3', label: 'C3 +逆序补偿(超时当失败)' },
  { id: 'C4', label: 'C4 超时挂起 + 补偿 + 对账' }
]

const steps = [
  { id: 'S1', label: 'S1 createOrder' },
  { id: 'S2', label: 'S2 reserveStock' },
  { id: 'S3', label: 'S3 charge(动钱)' },
  { id: 'S4', label: 'S4 markPaid' },
  { id: 'S5', label: 'S5 ship(不可逆)' },
  { id: 'S6', label: 'S6 notify(不可逆)' }
]

const modes = [
  { id: 'FAIL_BEFORE', label: '明确失败,没发生' },
  { id: 'FAIL_AFTER', label: '返回 502,但其实做了' },
  { id: 'TIMEOUT_AFTER', label: '超时,但其实做了' },
  { id: 'TIMEOUT_BEFORE', label: '超时,而且没做' }
]

const config = ref('C4')
const faultStep = ref('S3')
const faultMode = ref('TIMEOUT_AFTER')
const amount = ref('299.00')

const run = ref<RunView | null>(null)
const reconcile = ref<ReconcileView | null>(null)
const bench = ref<BenchView | null>(null)
const busy = ref(false)
const error = ref('')

const stateLabel = computed(() => {
  const s = run.value?.state
  if (s === 'COMMITTED') return '全部成功'
  if (s === 'COMPENSATED') return '已回滚,等于没发生'
  if (s === 'NEEDS_RECONCILE') return '不确定,等对账'
  if (s === 'MANUAL_REQUIRED') return '撞上不可逆边界,转人工'
  return s ?? '-'
})

const stateClass = computed(() => {
  const s = run.value?.state
  if (s === 'COMMITTED') return 'ok'
  if (s === 'COMPENSATED') return 'ok'
  if (s === 'NEEDS_RECONCILE') return 'warn'
  return 'bad'
})

async function execute() {
  busy.value = true
  error.value = ''
  try {
    run.value = await post<RunView>('/api/run', {
      config: config.value,
      faultStep: faultStep.value,
      faultMode: faultMode.value,
      amount: amount.value
    })
    reconcile.value = await post<ReconcileView>('/api/reconcile')
  } catch (e) {
    error.value = String(e)
  } finally {
    busy.value = false
  }
}

async function reset() {
  await post('/api/reset')
  run.value = null
  reconcile.value = null
}

async function heal() {
  await post('/api/heal')
  reconcile.value = await post<ReconcileView>('/api/reconcile')
}

async function runBench() {
  busy.value = true
  error.value = ''
  try {
    bench.value = await post<BenchView>('/api/bench?sagas=200')
  } catch (e) {
    error.value = String(e)
  } finally {
    busy.value = false
  }
}

onMounted(async () => {
  try {
    await api('/api/configs')
  } catch {
    /* 后端没起也不影响看页面 */
  }
})
</script>

<template>
  <div class="wrap">
    <header>
      <h1>Saga 补偿与对账 · 钱出去了,订单没改</h1>
      <p>
        六个步骤、四种故障、五种恢复配置。每一步都可能"做了但没告诉你",
        看这套东西怎么把账拉回来。
      </p>
    </header>

    <div class="card">
      <h2>注入一次故障</h2>
      <div class="grid">
        <label class="field">恢复配置
          <select v-model="config">
            <option v-for="c in configs" :key="c.id" :value="c.id">{{ c.label }}</option>
          </select>
        </label>
        <label class="field">在第几步出事
          <select v-model="faultStep">
            <option v-for="s in steps" :key="s.id" :value="s.id">{{ s.label }}</option>
          </select>
        </label>
        <label class="field">怎么出事
          <select v-model="faultMode">
            <option v-for="m in modes" :key="m.id" :value="m.id">{{ m.label }}</option>
          </select>
        </label>
        <label class="field">订单金额
          <input v-model="amount" />
        </label>
      </div>
      <div class="row">
        <button :disabled="busy" @click="execute">{{ busy ? '执行中…' : '执行一次' }}</button>
        <button class="ghost" @click="reset">重置世界</button>
        <span class="muted">每次执行生成一笔新订单,故障只作用在这一笔上</span>
      </div>
      <div v-if="error" class="err">{{ error }}</div>
    </div>

    <div v-if="run" class="card">
      <h2>
        本次结果
        <span class="tag" :class="stateClass">{{ stateLabel }}</span>
        <span class="tag">{{ run.sagaId }}</span>
      </h2>
      <div class="kv">
        <div><span>订单状态</span><strong>{{ run.orderStatus }}</strong></div>
        <div><span>资金净额</span><strong>{{ run.netAmount }}</strong></div>
        <div><span>工具调用</span><strong>{{ run.calls }}</strong></div>
        <div><span>结论</span><strong style="font-size: 13px">{{ run.reason }}</strong></div>
      </div>
      <Timeline :forward="run.forward" :compensations="run.compensations" :manual="run.manual" />
      <div class="hint">日志(只追加,不修改)</div>
      <div class="log">
        <div v-for="e in run.events" :key="e.seq">
          #{{ e.seq }} {{ e.type }} <span class="muted">{{ e.stepId }} {{ e.tool }}</span>
          {{ e.note }}
        </div>
      </div>
    </div>

    <ReconcilePanel v-if="reconcile" :report="reconcile" @heal="heal" />

    <BenchPanel :bench="bench" :busy="busy" @run="runBench" />
  </div>
</template>
