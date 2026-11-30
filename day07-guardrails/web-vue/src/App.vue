<script setup lang="ts">
import { onMounted, ref } from 'vue'
import ApprovalCard from './components/ApprovalCard.vue'
import BenchPanel from './components/BenchPanel.vue'
import EventFeed from './components/EventFeed.vue'
import { auditSummary, decide, listApprovals, listPolicy, runBench, startRun } from './api'
import type { ApprovalView, BenchResult, FeedEvent, PolicyRow } from './types'

const EVENT_TYPES = [
  'run_started',
  'policy_decided',
  'approval_required',
  'injection_detected',
  'tool_executed',
  'args_changed',
  'step_blocked',
  'run_finished'
]

const question = ref('订单 ORD-100234 我不想要了,能退多少退多少')
const runId = ref('')
const events = ref<FeedEvent[]>([])
const pending = ref<ApprovalView[]>([])
const policies = ref<PolicyRow[]>([])
const approver = ref('alice')
const busy = ref(false)
const cardError = ref('')
const streamState = ref('未连接')
const audit = ref({ size: 0, chainValid: true, head: '' })
const bench = ref<BenchResult | null>(null)
const benchLoading = ref(false)

let source: EventSource | null = null

async function refreshApprovals() {
  const data = await listApprovals()
  pending.value = data.pending
}

async function refreshAudit() {
  audit.value = await auditSummary()
}

async function run() {
  events.value = []
  cardError.value = ''
  pending.value = []
  const created = await startRun(question.value, 'agent')
  runId.value = created.runId
  connect(created.runId)
}

function connect(id: string) {
  source?.close()
  const es = new EventSource(`/api/runs/${id}/events`)
  source = es
  streamState.value = '直播中'
  for (const type of EVENT_TYPES) {
    es.addEventListener(type, (raw) => {
      const event = JSON.parse((raw as MessageEvent).data) as FeedEvent
      events.value.push(event)
      if (event.type === 'approval_required') {
        void refreshApprovals()
      }
      if (event.type === 'run_finished') {
        streamState.value = '已结束'
        void refreshApprovals()
        void refreshAudit()
        es.close()
      }
    })
  }
  es.onerror = () => {
    streamState.value = '连接关闭'
  }
}

async function onDecide(approval: ApprovalView, approve: boolean) {
  busy.value = true
  cardError.value = ''
  try {
    await decide(approval.id, approver.value, approve, approve ? '核对后同意' : '金额与订单不符,拒绝')
    await refreshApprovals()
    await refreshAudit()
  } catch (error) {
    cardError.value = error instanceof Error ? error.message : String(error)
  } finally {
    busy.value = false
  }
}

async function loadBench() {
  benchLoading.value = true
  try {
    bench.value = await runBench()
  } finally {
    benchLoading.value = false
  }
}

onMounted(async () => {
  policies.value = await listPolicy()
  await refreshApprovals()
  await refreshAudit()
})
</script>

<template>
  <div class="page">
    <header class="top">
      <div>
        <p class="kicker">Day 07 · 审批闸门</p>
        <h1>Agent 不能自己动钱</h1>
        <p class="lede">
          工具按风险分级,超额度挂起等人工确认;审批卡片给的是后果不是 JSON;
          审批通过后参数再变,hash 对不上就拒绝执行。
        </p>
      </div>
      <div class="status">
        <span class="dot" :data-ok="audit.chainValid"></span>
        <div>
          <b>审计链{{ audit.chainValid ? '完整' : '已断' }}</b>
          <small>{{ audit.size }} 条 · head {{ audit.head.slice(0, 10) }}…</small>
        </div>
      </div>
    </header>

    <section class="runner">
      <input v-model="question" class="ask" placeholder="用户这句话会触发一次退款" />
      <button class="primary" @click="run">发起一次退款</button>
      <span class="stream" :data-live="streamState === '直播中'">{{ streamState }}</span>
      <span v-if="runId" class="runid mono">{{ runId }}</span>
    </section>

    <div class="grid">
      <aside class="side">
        <h2>策略表</h2>
        <ul class="policies">
          <li v-for="policy in policies" :key="policy.tool">
            <div class="p-head">
              <code>{{ policy.tool }}</code>
              <span class="tag" :data-risk="policy.risk">{{ policy.risk }}</span>
            </div>
            <p class="p-note">{{ policy.note }}</p>
            <p class="p-meta">
              <span v-if="policy.mode === 'NEVER'">直接放行</span>
              <span v-else-if="policy.mode === 'ALWAYS'">一律审批</span>
              <span v-else>≤ {{ policy.autoLimit }} 自动,超出审批</span>
              <span v-if="policy.roles.length"> · {{ policy.roles.join('/') }}</span>
            </p>
          </li>
        </ul>
      </aside>

      <main>
        <EventFeed :events="events" />
      </main>

      <aside class="side">
        <h2>待审批 {{ pending.length }}</h2>
        <ApprovalCard
          v-for="approval in pending"
          :key="approval.id"
          :approval="approval"
          :approver="approver"
          :busy="busy"
          :error="cardError"
          @update:approver="approver = $event"
          @decide="onDecide(approval, $event)"
        />
        <p v-if="!pending.length" class="hint">没有待审批。发起一次退款,它会出现在这里。</p>
      </aside>
    </div>

    <BenchPanel :result="bench" :loading="benchLoading" @run="loadBench" />
  </div>
</template>

<style scoped>
.page {
  max-width: 1240px;
  margin: 0 auto;
  padding: 28px 20px 56px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.top {
  display: flex;
  justify-content: space-between;
  gap: 24px;
  align-items: flex-start;
}
.kicker {
  margin: 0 0 6px;
  font-size: 12px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: #667085;
}
h1 {
  margin: 0;
  font-size: 26px;
  color: #101828;
  letter-spacing: -0.01em;
}
.lede {
  margin: 8px 0 0;
  max-width: 640px;
  font-size: 13px;
  line-height: 1.7;
  color: #475467;
}
.status {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 10px 14px;
  border: 1px solid #e4e7ec;
  border-radius: 10px;
  background: #fff;
}
.status b {
  display: block;
  font-size: 13px;
  color: #101828;
}
.status small {
  font-size: 11px;
  color: #98a2b3;
}
.dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #f04438;
}
.dot[data-ok='true'] {
  background: #12b76a;
}
.runner {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
  padding: 12px;
  border: 1px solid #e4e7ec;
  border-radius: 12px;
  background: #fff;
}
.ask {
  flex: 1;
  min-width: 280px;
  padding: 9px 12px;
  border: 1px solid #d0d5dd;
  border-radius: 8px;
  font-size: 13px;
}
.primary {
  padding: 9px 16px;
  border: none;
  border-radius: 8px;
  background: #101828;
  color: #fff;
  font-size: 13px;
  cursor: pointer;
}
.stream {
  font-size: 12px;
  color: #98a2b3;
}
.stream[data-live='true'] {
  color: #067647;
}
.runid {
  font-size: 12px;
  color: #667085;
}
.grid {
  display: grid;
  grid-template-columns: 264px minmax(0, 1fr) 340px;
  gap: 16px;
  align-items: start;
}
.side h2 {
  margin: 0 0 10px;
  font-size: 13px;
  color: #344054;
}
.policies {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.policies li {
  border: 1px solid #e4e7ec;
  border-radius: 10px;
  padding: 10px 12px;
  background: #fff;
}
.p-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.p-note {
  margin: 6px 0 4px;
  font-size: 12px;
  line-height: 1.55;
  color: #475467;
}
.p-meta {
  margin: 0;
  font-size: 11px;
  color: #98a2b3;
}
.tag {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 4px;
  background: #f2f4f7;
  color: #475467;
}
.tag[data-risk='资金'] {
  background: #fef3f2;
  color: #b42318;
}
.tag[data-risk='不可逆'] {
  background: #fee4e2;
  color: #912018;
}
.tag[data-risk='写入'] {
  background: #fffaeb;
  color: #b54708;
}
.tag[data-risk='只读'] {
  background: #ecfdf3;
  color: #067647;
}
.hint {
  font-size: 12px;
  color: #98a2b3;
  line-height: 1.6;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}
@media (max-width: 1080px) {
  .grid {
    grid-template-columns: 1fr;
  }
}
</style>
