<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  api,
  KIND_COLOR,
  KIND_LABEL,
  REASON_LABEL,
  pct,
  type Assemble,
  type ContextRow,
  type CurveRow,
  type RouterRow,
  type Session
} from './api'

const session = ref<Session | null>(null)
const result = ref<Assemble | null>(null)
const curve = ref<CurveRow[]>([])
const contextRows = ref<ContextRow[]>([])
const routerRows = ref<RouterRow[]>([])
const loading = ref(false)
const error = ref('')

const budget = ref(2800)
const policy = ref('STABLE_PREFIX')
const useCache = ref(true)
const prefixNonce = ref(false)
const tier = ref('LARGE')
const autoRoute = ref(false)

const policies = [
  { value: 'FULL', label: 'C0 全量直塞' },
  { value: 'TAIL', label: 'C1 尾部截断' },
  { value: 'PRIORITY', label: 'C2 分数淘汰' },
  { value: 'PRIORITY_SUMMARY', label: 'C3 淘汰 + 摘要' },
  { value: 'STABLE_PREFIX', label: 'C4 稳定前缀 + 缓存' }
]

const kindOrder = ['SYSTEM', 'TOOL_SCHEMA', 'MEMORY', 'SUMMARY', 'RETRIEVAL', 'TURN', 'QUESTION']

const segments = computed(() => {
  if (!result.value) return []
  const byKind = result.value.tokensByKind
  return kindOrder
    .filter((k) => (byKind[k] ?? 0) > 0)
    .map((k) => ({ kind: k, tokens: byKind[k] }))
})

const barMax = computed(() => (result.value ? Math.max(result.value.tokens, result.value.budget) : 1))

const keptRows = computed(() => result.value?.kept ?? [])
const droppedRows = computed(() => result.value?.dropped ?? [])

const evidenceList = computed(() => {
  if (!result.value || !session.value) return []
  return session.value.requiredEvidence.map((id) => ({
    id,
    status: result.value!.evidence[id] ?? 'ABSENT'
  }))
})

const costSaving = computed(() => {
  if (!result.value) return 0
  return 1 - result.value.costPer1k / result.value.fullCostPer1k
})

const chart = computed(() => {
  if (!curve.value.length) return null
  const w = 600
  const h = 200
  const padL = 46
  const padB = 24
  const padT = 12
  const maxY = Math.max(...curve.value.map((r) => r.cumulativeRaw)) * 1.05
  const stepX = (w - padL - 12) / (curve.value.length - 1)
  const y = (v: number) => padT + (h - padT - padB) * (1 - v / maxY)
  const x = (i: number) => padL + i * stepX
  const line = (key: 'cumulativeRaw' | 'cumulativeBudgeted') =>
    curve.value.map((r, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(r[key]).toFixed(1)}`).join(' ')
  return {
    w,
    h,
    lineRaw: line('cumulativeRaw'),
    lineBudget: line('cumulativeBudgeted'),
    dots: curve.value.map((r, i) => ({ cx: x(i), cy: y(r.cumulativeBudgeted), hit: r.cacheHit })),
    ticks: [0, 0.5, 1].map((f) => ({ yy: y(maxY * f), label: (maxY * f).toFixed(2) })),
    xLabels: curve.value.filter((r) => r.turn === 1 || r.turn % 3 === 0).map((r, i) => ({
      xx: x(curve.value.indexOf(r)),
      label: String(r.turn)
    }))
  }
})

async function run() {
  loading.value = true
  error.value = ''
  try {
    result.value = await api.assemble({
      budget: budget.value,
      policy: policy.value,
      useCache: useCache.value,
      prefixNonce: prefixNonce.value,
      tier: tier.value,
      autoRoute: autoRoute.value
    })
  } catch (e) {
    error.value = String(e)
  } finally {
    loading.value = false
  }
}

async function resetCache() {
  await api.resetCache()
  await run()
}

onMounted(async () => {
  session.value = await api.session()
  await run()
  curve.value = await api.curve()
  contextRows.value = await api.context()
  routerRows.value = await api.router()
})
</script>

<template>
  <div class="wrap">
    <h1>上下文预算台 · 装配 / 缓存 / 路由</h1>
    <p class="sub">
      同一份上下文({{ session?.rawTokens ?? 0 }} token),换装配策略、换预算、换模型档位,看钱和正确率怎么变。
      连点两次「装配」能看到缓存命中,打开「前缀塞追踪号」会看到命中率归零。
    </p>

    <div v-if="session" class="hint">
      当前任务:{{ session.question }} · 真实难度 D{{ session.difficulty }} · 需要证据
      {{ session.requiredEvidence.join('、') }}<span v-if="session.needsMemory"> · 依赖记忆摘要</span>
    </div>

    <div class="panel">
      <h2>装配参数</h2>
      <div class="controls">
        <label class="field">
          预算 token
          <input v-model.number="budget" type="range" min="800" max="6000" step="100" />
          <span class="mono">{{ budget }}</span>
        </label>
        <label class="field">
          策略
          <select v-model="policy">
            <option v-for="p in policies" :key="p.value" :value="p.value">{{ p.label }}</option>
          </select>
        </label>
        <label class="field">
          档位
          <select v-model="tier" :disabled="autoRoute">
            <option v-for="t in session?.tiers ?? []" :key="t.code" :value="t.code.toUpperCase()">
              {{ t.code.toUpperCase() }} · 能力 {{ t.capability }} · 窗口 {{ t.attentionWindow }} · {{ t.inputPrice }}元/M
            </option>
          </select>
        </label>
        <label class="switch"><input v-model="useCache" type="checkbox" /> 前缀缓存</label>
        <label class="switch"><input v-model="prefixNonce" type="checkbox" /> 前缀塞追踪号</label>
        <label class="switch"><input v-model="autoRoute" type="checkbox" /> 分级路由</label>
        <button :disabled="loading" @click="run">{{ loading ? '装配中…' : '装配' }}</button>
        <button class="ghost" @click="resetCache">重置缓存</button>
      </div>
      <p v-if="error" class="note" style="color: var(--bad)">{{ error }}</p>
    </div>

    <div v-if="result" class="grid">
      <div class="panel">
        <h2>预算条 · 实际装进模型的内容</h2>
        <div class="bar" :style="{ width: '100%' }">
          <div
            v-for="s in segments"
            :key="s.kind"
            class="seg"
            :style="{
              width: (s.tokens / barMax) * 100 + '%',
              background: KIND_COLOR[s.kind]
            }"
            :title="KIND_LABEL[s.kind] + ' ' + s.tokens + ' token'"
          >
            {{ s.tokens > 220 ? KIND_LABEL[s.kind] : '' }}
          </div>
        </div>
        <div class="bar-scale">
          <span>0</span>
          <span>预算 {{ result.budget }}</span>
          <span>原始 {{ result.rawTokens }}</span>
        </div>
        <div class="legend">
          <span v-for="s in segments" :key="s.kind">
            <i :style="{ background: KIND_COLOR[s.kind] }" />{{ KIND_LABEL[s.kind] }} {{ s.tokens }}
          </span>
        </div>
        <p class="note">
          实际 {{ result.tokens }} token(省 {{ pct(result.savedRatio) }}),被淘汰
          {{ result.dropped.length }} 条;前缀 {{ result.prefixTokens }} token,
          哈希 <code>{{ result.prefixHash }}</code>
        </p>
      </div>

      <div class="panel">
        <h2>这一轮的账</h2>
        <div class="stats">
          <div class="stat" :class="costSaving > 0.5 ? 'good' : 'warn'">
            <b>{{ result.costPer1k.toFixed(2) }} 元</b>
            <span>千次调用成本(全量直塞 {{ result.fullCostPer1k.toFixed(2) }})</span>
          </div>
          <div class="stat" :class="result.cacheHit ? 'good' : 'bad'">
            <b>{{ result.cacheHit ? '命中' : '未命中' }}</b>
            <span>前缀缓存,累计命中率 {{ pct(result.cacheHitRate) }}</span>
          </div>
          <div class="stat">
            <b>{{ Math.round(result.latencyMs) }} ms</b>
            <span>预估延迟(全量 {{ Math.round(result.fullLatencyMs) }} ms)</span>
          </div>
          <div class="stat" :class="result.tier === 'large' ? 'bad' : 'good'">
            <b>{{ result.tier }}</b>
            <span>路由给 {{ result.routedFrom }} · 分数 {{ result.routeScore }}</span>
          </div>
        </div>
        <p class="note">{{ result.routeReason }}</p>
        <p class="note">
          关键证据:
          <span v-for="ev in evidenceList" :key="ev.id" style="margin-right: 8px">
            <code>{{ ev.id }}</code>
            <span class="tag" :class="ev.status === 'FULL' ? 'ev' : ev.status === 'DEGRADED' ? 'deg' : 'miss'">
              {{ ev.status }}
            </span>
          </span>
          <br />
          记忆摘要 <span class="tag" :class="result.memoryKept ? 'ev' : 'miss'">{{
            result.memoryKept ? '保留' : '已丢'
          }}</span>
          <span v-if="result.needsMemory" class="note"> · 这个任务丢了记忆就答不了</span>
        </p>
      </div>
    </div>

    <div v-if="result" class="grid">
      <div class="panel">
        <h2>片段明细({{ result.kept.length }} 保留 / {{ result.dropped.length }} 淘汰)</h2>
        <div class="items">
          <div v-for="it in keptRows" :key="it.id" class="row">
            <span class="tag">{{ KIND_LABEL[it.kind] }}</span>
            <span>
              <code>{{ it.id }}</code>
              <span
                v-if="session?.requiredEvidence.includes(it.id)"
                class="tag ev"
                style="margin-left: 6px"
                >证据</span
              >
            </span>
            <span style="text-align: right">{{ it.tokens }}</span>
          </div>
          <div v-for="it in droppedRows" :key="'d-' + it.id" class="row dropped">
            <span class="tag">{{ KIND_LABEL[it.kind] }}</span>
            <span><code>{{ it.id }}</code> · {{ REASON_LABEL[it.reason] ?? it.reason }}</span>
            <span style="text-align: right">{{ it.tokens }}</span>
          </div>
        </div>
      </div>

      <div class="panel">
        <h2>12 轮会话的累计成本</h2>
        <svg v-if="chart" class="chart" :viewBox="`0 0 ${chart.w} ${chart.h}`" preserveAspectRatio="none">
          <line
            v-for="t in chart.ticks"
            :key="t.label"
            class="axis"
            x1="46"
            :y1="t.yy"
            :x2="chart.w - 12"
            :y2="t.yy"
          />
          <text v-for="t in chart.ticks" :key="'l' + t.label" class="axis-text" x="4" :y="t.yy + 3">
            {{ t.label }}
          </text>
          <path class="curve-raw" :d="chart.lineRaw" />
          <path class="curve-budget" :d="chart.lineBudget" />
          <circle
            v-for="(d, i) in chart.dots"
            :key="'d' + i"
            class="curve-dot"
            :cx="d.cx"
            :cy="d.cy"
            r="2.6"
          />
          <text
            v-for="x in chart.xLabels"
            :key="'x' + x.label"
            class="axis-text"
            :x="x.xx"
            :y="chart.h - 6"
          >
            {{ x.label }}
          </text>
        </svg>
        <div class="legend">
          <span><i style="background: var(--bad)" />全量重发</span>
          <span><i style="background: var(--good)" />预算 + 缓存</span>
        </div>
        <p class="note">
          12 轮累计:全量
          {{ curve.length ? curve[curve.length - 1].cumulativeRaw.toFixed(2) : 0 }} 元,预算
          {{ curve.length ? curve[curve.length - 1].cumulativeBudgeted.toFixed(2) : 0 }} 元。
          每一轮都在为前面所有轮付费,所以累计成本是二次的。
        </p>
      </div>
    </div>

    <div class="panel">
      <h2>评测一 · 装配策略 × 200 任务</h2>
      <table>
        <thead>
          <tr>
            <th>配置</th>
            <th>成功率</th>
            <th>证据丢</th>
            <th>记忆丢</th>
            <th>降级</th>
            <th>溢出</th>
            <th>平均输入</th>
            <th>省 token</th>
            <th>缓存命中</th>
            <th>元/千次</th>
            <th>p95 ms</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in contextRows" :key="r.config" :class="r.successRate > 0.9 ? 'best' : ''">
            <td>{{ r.config }}</td>
            <td>{{ pct(r.successRate) }}</td>
            <td>{{ r.missingEvidence }}</td>
            <td>{{ r.memoryLost }}</td>
            <td>{{ r.degraded }}</td>
            <td>{{ r.distracted }}</td>
            <td>{{ r.avgInputTokens }}</td>
            <td>{{ pct(r.tokenSavePct) }}</td>
            <td>{{ pct(r.cacheHitPct) }}</td>
            <td>{{ r.costPer1k.toFixed(1) }}</td>
            <td>{{ r.p95Ms.toFixed(0) }}</td>
          </tr>
        </tbody>
      </table>
    </div>

    <div class="panel">
      <h2>评测二 · 用哪个模型 × 400 任务</h2>
      <table>
        <thead>
          <tr>
            <th>策略</th>
            <th>成功率</th>
            <th>判小</th>
            <th>判大</th>
            <th>升级</th>
            <th>救回</th>
            <th>能力失败</th>
            <th>溢出</th>
            <th>元/千次</th>
            <th>成本指数</th>
            <th>p95 ms</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="r in routerRows"
            :key="r.strategy"
            :class="r.strategy.includes('收紧') ? 'best' : r.strategy.includes('小模型') ? 'bad-row' : ''"
          >
            <td>{{ r.strategy }}</td>
            <td>{{ pct(r.successRate) }}</td>
            <td>{{ r.misrouteUnder }}</td>
            <td>{{ r.misrouteOver }}</td>
            <td>{{ r.escalated }}</td>
            <td>{{ r.escalateSuccess }}</td>
            <td>{{ r.capFail }}</td>
            <td>{{ r.distractFail }}</td>
            <td>{{ r.avgCostPer1k.toFixed(2) }}</td>
            <td>{{ r.costVsLarge.toFixed(0) }}</td>
            <td>{{ r.p95Ms.toFixed(0) }}</td>
          </tr>
        </tbody>
      </table>
      <p class="note">
        成本指数 100 = 全用大模型。把小模型塞到 87% 窗口,成功率掉 7 个点而且升级重试也救不回来 ——
        「漏看了」不会报错。
      </p>
    </div>
  </div>
</template>
