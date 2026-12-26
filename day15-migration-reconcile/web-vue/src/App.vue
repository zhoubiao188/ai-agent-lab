<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  api,
  OUTCOME_LABEL,
  type DrainRow,
  type DriftRow,
  type EventResult,
  type MatrixRow,
  type Outcome,
  type PolicyInfo,
  type QueryRow,
  type ScenarioInfo,
  type StrategyInfo
} from './api'

type Tab = 'matrix' | 'query' | 'drain' | 'drift' | 'replay'

const tab = ref<Tab>('matrix')
const err = ref('')

const matrix = ref<MatrixRow[]>([])
const query = ref<QueryRow[]>([])
const drain = ref<DrainRow[]>([])
const drift = ref<DriftRow[]>([])
const scenarios = ref<ScenarioInfo[]>([])
const strategies = ref<StrategyInfo[]>([])
const policies = ref<PolicyInfo[]>([])

const SCENS = ['S1', 'S2', 'S3', 'S4', 'S5', 'S6', 'S7']

const SHORT: Record<Outcome, string> = {
  OK: '正确',
  DUPLICATE: '重复',
  WRONG_AMOUNT: '金额错',
  SILENT_LOSS: '丢单',
  WRONG_EFFECT: '语义错',
  STUCK: '卡住',
  MANUAL: '人工'
}

function tone(o: Outcome): string {
  if (o === 'OK') return 'ok'
  if (o === 'DUPLICATE' || o === 'WRONG_AMOUNT' || o === 'WRONG_EFFECT') return 'bad'
  if (o === 'SILENT_LOSS') return 'warn'
  return 'mute'
}

onMounted(async () => {
  try {
    const r = await Promise.all([
      api.matrix(),
      api.queryTimeout(),
      api.drain(),
      api.drift(),
      api.scenarios(),
      api.strategies(),
      api.policies()
    ])
    matrix.value = r[0]
    query.value = r[1]
    drain.value = r[2]
    drift.value = r[3]
    scenarios.value = r[4]
    strategies.value = r[5]
    policies.value = r[6]
  } catch (e) {
    err.value = String(e)
  }
})

/* ---------------- 交互回放 ---------------- */
const rScenario = ref('S1')
const rStrategy = ref('C2_LOOKUP')
const rTimeout = ref(0)
const rPolicy = ref('P4_RETRY_SAME_KEY')
const result = ref<EventResult | null>(null)
const busy = ref(false)

async function runReplay() {
  busy.value = true
  err.value = ''
  try {
    result.value = await api.replay(rScenario.value, rStrategy.value, Number(rTimeout.value), rPolicy.value)
  } catch (e) {
    err.value = String(e)
  } finally {
    busy.value = false
  }
}

function badTotal(row: QueryRow, qi: number): number {
  const b = row.bad[qi] || [0, 0, 0]
  return b[0] + b[1] + b[2]
}

function badText(row: QueryRow, qi: number): string {
  const b = row.bad[qi] || [0, 0, 0]
  const parts: string[] = []
  if (b[0]) parts.push('重复 ' + b[0])
  if (b[1]) parts.push('丢单 ' + b[1])
  if (b[2]) parts.push('挂起 ' + b[2])
  return parts.length ? parts.join(' · ') : '无'
}
</script>

<template>
  <div class="app">
    <header class="top">
      <div>
        <h1>跨版本迁移的状态对账</h1>
        <p class="sub">摘要带不走「做到一半的工具调用」：交班单 · 到岸三态对账 · 契约适配 · 遗留排空 · epoch 栅栏</p>
      </div>
      <span class="tag">Day 15 · Java 17 + Spring Boot 3 + Vue 3</span>
    </header>

    <nav class="tabs">
      <button :class="{ on: tab === 'matrix' }" @click="tab = 'matrix'">表 1 · 五档配置 × 七类场景</button>
      <button :class="{ on: tab === 'query' }" @click="tab = 'query'">表 2 · 对账查询超时</button>
      <button :class="{ on: tab === 'drain' }" @click="tab = 'drain'">表 3 · 排水先行</button>
      <button :class="{ on: tab === 'drift' }" @click="tab = 'drift'">表 4 · 契约漂移</button>
      <button :class="{ on: tab === 'replay' }" @click="tab = 'replay'">交互回放</button>
    </nav>

    <div v-if="err" class="err">{{ err }}</div>

    <!-- 表 1 -->
    <section v-if="tab === 'matrix'" class="panel">
      <h2>表 1 · 五档配置 × 七类在途场景（每格 60 次，共 2,100 次迁移）</h2>
      <p class="lead">同一批地面真相，只换迁移协议。正确率从 C0 的 14.3% 抬到 C4 的 100%，每一档只多做一件事。</p>
      <div style="overflow-x: auto">
        <table>
          <thead>
            <tr>
              <th>档</th>
              <th>配置</th>
              <th v-for="s in SCENS" :key="s" :title="s">{{ s }}</th>
              <th class="num">正确</th>
              <th class="num">重复</th>
              <th class="num">金额错</th>
              <th class="num">丢单</th>
              <th class="num">卡住</th>
              <th style="min-width: 150px">正确率</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in matrix" :key="r.code">
              <td class="mono"><b>{{ r.code }}</b></td>
              <td>{{ r.label }}</td>
              <td v-for="(c, i) in r.cells" :key="i">
                <span class="cell" :class="tone(c)">{{ SHORT[c] }}</span>
              </td>
              <td class="num">{{ r.ok }}</td>
              <td class="num">{{ r.dup }}</td>
              <td class="num">{{ r.wrong }}</td>
              <td class="num">{{ r.loss }}</td>
              <td class="num">{{ r.stuck }}</td>
              <td>
                <div class="bar" :class="{ bad: r.okPct < 60 }"><i :style="{ width: r.okPct + '%' }"></i></div>
                <span class="small mono">{{ r.okPct.toFixed(1) }}% / {{ r.total }}</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="legend">
        <span style="color: var(--good)">正确</span>
        <span style="color: var(--bad)">重复 / 金额错</span>
        <span style="color: var(--warn)">丢单</span>
        <span style="color: var(--mute)">卡住 / 人工</span>
        <span>S1 已扣未确认 · S2 已发未决已生效 · S3 已发未决未生效 · S4 已成台账丢失 · S5 单位漂移 · S6 工具下线 · S7 下线工具移交重投×2</span>
      </div>
    </section>

    <!-- 表 2 -->
    <section v-if="tab === 'query'" class="panel">
      <h2>表 2 · 对账查询超时策略（固定 C3，6 场景 × 60 次 = 360 次/档）</h2>
      <p class="lead">账本查询也会超时。超时不是一个错误，是一个必须显式表态的分支：当它没发生会重复扣款，当它发生了会静默丢单。</p>
      <table>
        <thead>
          <tr>
            <th>策略</th>
            <th>超时处理</th>
            <th>出错形态</th>
            <th v-for="q in [5, 15, 30]" :key="q">q = {{ q }}%</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in query" :key="r.code">
            <td class="mono"><b>{{ r.code }}</b></td>
            <td>{{ r.label }}</td>
            <td><span class="badge mute">{{ r.shape }}</span></td>
            <td v-for="(q, qi) in r.rates" :key="qi">
              <span class="badge" :class="badTotal(r, qi) === 0 ? 'ok' : 'bad'">{{ badTotal(r, qi) }} 次</span>
              <div class="small">{{ badText(r, qi) }}</div>
            </td>
          </tr>
        </tbody>
      </table>
      <p class="hint">重查 + 同键兜底（P4）把重复、丢单、挂起同时压到 0：超时不可怕，怕的是把超时当成一个确定的答案。</p>
    </section>

    <!-- 表 3 -->
    <section v-if="tab === 'drain'" class="panel">
      <h2>表 3 · 排水先行：先等在途归零再搬家，最多等多久（400 次迁移时刻）</h2>
      <p class="lead">能排空就别带着在途搬家。等待上限越大，交班单越少，但用户这一回合的延迟越高；不设上限会被 1% 的人工审批拖成 6 小时。</p>
      <table>
        <thead>
          <tr>
            <th>等待上限</th>
            <th class="num">走交班单</th>
            <th style="min-width: 170px">占比</th>
            <th class="num">p50 延迟</th>
            <th class="num">p95 延迟</th>
            <th class="num">最大延迟</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in drain" :key="r.window">
            <td><b>{{ r.window }}</b></td>
            <td class="num">{{ r.fallback }} / {{ r.total }}</td>
            <td>
              <div class="bar brand"><i :style="{ width: r.fallbackPct + '%' }"></i></div>
              <span class="small mono">{{ r.fallbackPct.toFixed(1) }}%</span>
            </td>
            <td class="num">{{ r.p50Sec }}s</td>
            <td class="num">{{ r.p95Sec }}s</td>
            <td class="num">{{ r.maxSec >= 3600 ? (r.maxSec / 3600).toFixed(0) + 'h' : r.maxSec + 's' }}</td>
          </tr>
        </tbody>
      </table>
      <p class="hint">推荐 60s：交班单从 54.3% 降到 5.5%，p95 只多等 60 秒；拉到 ∞ 只省掉最后 2%，max 却变成 21,600 秒。</p>
    </section>

    <!-- 表 4 -->
    <section v-if="tab === 'drift'" class="panel">
      <h2>表 4 · 五类契约漂移 × 三种处理（每格 120 次）</h2>
      <p class="lead">最危险的不是改参数，是「同名同参、语义翻转」：schema 指纹 diff 一字不差，示例却从整单取消变成了只取消一件。</p>
      <table>
        <thead>
          <tr>
            <th>漂移</th>
            <th>v1 → v2 的改动</th>
            <th>指纹可见</th>
            <th>无处理</th>
            <th>契约适配器</th>
            <th>遗留排空</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in drift" :key="r.drift">
            <td><b>{{ r.drift }}</b></td>
            <td class="mono">{{ r.change }}</td>
            <td>
              <span class="badge" :class="r.detectable ? 'ok' : 'bad'">{{ r.detectable ? '能' : '不能' }}</span>
            </td>
            <td v-for="(o, i) in [r.none, r.adapter, r.drain]" :key="i">
              <span class="cell" :class="tone(o)">{{ OUTCOME_LABEL[o] }} {{ r.n }}/{{ r.n }}</span>
            </td>
          </tr>
        </tbody>
      </table>
      <p class="hint">适配器救得了前四类，救不了下线工具（只能转人工）；遗留排空通道五类通吃，代价是旧执行器要留着排空队列。</p>
    </section>

    <!-- 交互回放 -->
    <section v-if="tab === 'replay'" class="panel">
      <h2>交互回放 · 选一个场景和一档配置，跑一次迁移</h2>
      <p class="lead">每一步都来自后端的确定性模拟：交班单内容、查账结果（APPLIED / NOT_APPLIED / 超时）、决策、扣款笔数与金额。</p>
      <div class="form">
        <div class="field">
          <label>在途场景</label>
          <select v-model="rScenario">
            <option v-for="s in scenarios" :key="s.id" :value="s.id">{{ s.id }} · {{ s.label }}</option>
          </select>
        </div>
        <div class="field">
          <label>迁移配置</label>
          <select v-model="rStrategy">
            <option v-for="s in strategies" :key="s.id" :value="s.id">{{ s.code }} · {{ s.label }}</option>
          </select>
        </div>
        <div class="field">
          <label>查账超时率</label>
          <select v-model.number="rTimeout">
            <option :value="0">0（账本正常）</option>
            <option :value="0.15">15%</option>
            <option :value="1">100%（必超时）</option>
          </select>
        </div>
        <div class="field">
          <label>超时策略</label>
          <select v-model="rPolicy">
            <option v-for="p in policies" :key="p.id" :value="p.id">{{ p.code }} · {{ p.label }}</option>
          </select>
        </div>
        <button class="primary" :disabled="busy" @click="runReplay">{{ busy ? '跑……' : '跑一次' }}</button>
      </div>

      <template v-if="result">
        <div class="result-head">
          <span class="badge" :class="tone(result.outcome)">{{ OUTCOME_LABEL[result.outcome] }}</span>
          <span class="big">{{ result.charges }} 笔 · {{ (result.totalCents / 100).toFixed(2) }} 元</span>
          <span class="small">期望：1 笔 / 12.00 元</span>
        </div>
        <pre class="trace">{{ result.trace.join('\n') }}</pre>
        <div class="chips">
          <span class="chip">策略 {{ result.strategy }}</span>
          <span class="chip">场景 {{ result.scenario }}</span>
          <span class="chip">扣款 {{ result.charges }} 笔</span>
          <span class="chip">合计 {{ result.totalCents }} 分</span>
        </div>
      </template>
      <p v-else class="hint">提示：先试试 S4 × C1（台账丢失 + 盲重放 → 重复），再换 C2（资源水线回查 → 正确）；再试试 S7 × C3（双投 → 重复）和 C4（栅栏 → 正确）。</p>
    </section>
  </div>
</template>
