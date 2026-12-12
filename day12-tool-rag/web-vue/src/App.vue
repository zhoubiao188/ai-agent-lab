<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api, MODE_LABEL, num, pct, yuan, type ChurnRow, type KRow, type Row, type Trace, type VagueRow } from './api'

const summary = ref('')
const trace = ref<Trace | null>(null)
const matrix = ref<Row[]>([])
const kRows = ref<KRow[]>([])
const churn = ref<ChurnRow[]>([])
const vague = ref<VagueRow[]>([])

const mode = ref('RAG_STABLE')
const k = ref(8)
const session = ref(2)
const loading = ref(false)
const error = ref('')

const modes = Object.keys(MODE_LABEL)

async function replay() {
  loading.value = true
  error.value = ''
  try {
    trace.value = await api.replay(mode.value, k.value, session.value)
  } catch (e) {
    error.value = String(e)
  } finally {
    loading.value = false
  }
}

async function reload() {
  await replay()
}

const maxInput = computed(() => Math.max(1, ...(trace.value?.steps.map((s) => s.inputTokens) ?? [1])))

const kMaxCost = computed(() => Math.max(1, ...kRows.value.map((r) => r.costPer1k)))
const churnMaxCost = computed(() => Math.max(1, ...churn.value.map((r) => r.costPer1k)))

const bestRow = computed(() => {
  if (!matrix.value.length) return ''
  // 成功率高、成本低,取一个简单折中:成功率 / 成本
  let best = matrix.value[0]
  let bestScore = -1
  for (const r of matrix.value) {
    const s = r.successRate / Math.max(0.01, r.costPer1k)
    if (s > bestScore) {
      bestScore = s
      best = r
    }
  }
  return best.config
})

onMounted(async () => {
  summary.value = (await api.summary()).text
  matrix.value = await api.matrix()
  kRows.value = await api.kSweep()
  churn.value = await api.churn()
  vague.value = await api.vague()
  await replay()
})
</script>

<template>
  <div class="wrap">
    <h1>Day 12 · 工具集装载台</h1>
    <p class="sub">{{ summary }}</p>

    <div class="hint">
      工具块在请求的第 0 个字节。所以“换一个工具”从来不是换一句话,是把后面的系统提示词和全部历史
      一起作废重读。这张台子上的四个实验,量的都是这件事的账。
    </div>

    <div class="panel">
      <h2>会话回放 · 每一步的缓存账</h2>
      <div class="controls">
        <label class="field">
          策略
          <select v-model="mode" @change="reload">
            <option v-for="m in modes" :key="m" :value="m">{{ MODE_LABEL[m] }}</option>
          </select>
        </label>
        <label class="field">
          top-K
          <input v-model.number="k" type="number" min="1" max="32" @change="reload" />
        </label>
        <label class="field">
          会话编号
          <input v-model.number="session" type="number" min="0" max="59" @change="reload" />
        </label>
        <button :disabled="loading" @click="reload">{{ loading ? '计算中…' : '重算' }}</button>
        <span class="sub" style="margin: 0">{{ trace ? `${trace.sessionId} · ${trace.topic} · ${trace.config}` : '' }}</span>
      </div>

      <p v-if="error" class="note" style="color: var(--bad)">{{ error }}</p>

      <table v-if="trace" style="margin-top: 12px">
        <thead>
          <tr>
            <th>轮</th>
            <th>用户说了什么</th>
            <th>工具数</th>
            <th>工具 tok</th>
            <th>输入 tok</th>
            <th>缓存 tok</th>
            <th>命中</th>
            <th>变更</th>
            <th>覆盖</th>
            <th>成本</th>
            <th>延迟</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="s in trace.steps" :key="s.turn" :class="{ 'bad-row': !s.requiredCovered }">
            <td>{{ s.turn }}</td>
            <td style="text-align: left; white-space: normal">
              {{ s.query }}
              <span v-if="s.vague" class="tag deg">模糊</span>
            </td>
            <td>{{ s.tools.length }}</td>
            <td>{{ num(s.toolTokens) }}</td>
            <td>{{ num(s.inputTokens) }}</td>
            <td>{{ num(s.cachedTokens) }}</td>
            <td>{{ s.cachePct.toFixed(1) }}%</td>
            <td>{{ s.changed ? '是' : '—' }}</td>
            <td>
              <span :class="['tag', s.requiredCovered ? 'ev' : 'miss']">
                {{ s.requiredCovered ? '够用' : '缺工具' }}
              </span>
            </td>
            <td>{{ yuan(s.costYuan) }}</td>
            <td>{{ s.ms }} ms</td>
          </tr>
        </tbody>
      </table>

      <div v-if="trace" style="margin-top: 12px">
        <div v-for="s in trace.steps" :key="'bar' + s.turn" style="margin-bottom: 8px">
          <div class="bar" style="height: 22px">
            <div
              class="seg"
              :style="{
                width: (s.cachedTokens / maxInput) * 100 + '%',
                background: 'var(--good)'
              }"
            >
              {{ s.cachedTokens > 400 ? '缓存 ' + num(s.cachedTokens) : '' }}
            </div>
            <div
              class="seg"
              :style="{
                width: ((s.inputTokens - s.cachedTokens) / maxInput) * 100 + '%',
                background: 'var(--k-retrieval)'
              }"
            >
              {{ s.inputTokens - s.cachedTokens > 400 ? '原价 ' + num(s.inputTokens - s.cachedTokens) : '' }}
            </div>
          </div>
        </div>
        <div class="legend">
          <span><i style="background: var(--good)"></i>命中缓存(0.1x)</span>
          <span><i style="background: var(--k-retrieval)"></i>按原价重读</span>
          <span>本会话合计 {{ yuan(trace.totalCostYuan) }} · 命中 {{ trace.cachePct }}% · 变更 {{ trace.changes }} 次</span>
        </div>
      </div>
    </div>

    <div class="panel">
      <h2>表 1 · 七种装载策略 × 240 轮</h2>
      <table>
        <thead>
          <tr>
            <th>配置</th>
            <th>成功</th>
            <th>成功率</th>
            <th>误伤</th>
            <th>缺失</th>
            <th>重试</th>
            <th>工具数</th>
            <th>工具 tok</th>
            <th>输入 tok</th>
            <th>命中</th>
            <th>元/千轮</th>
            <th>变更/千</th>
            <th>延迟</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in matrix" :key="r.config" :class="{ best: r.config === bestRow }">
            <td>{{ r.config }}</td>
            <td>{{ r.success }}</td>
            <td>{{ pct(r.successRate) }}</td>
            <td>{{ r.harmful }}</td>
            <td>{{ r.absent }}</td>
            <td>{{ r.retried }}</td>
            <td>{{ r.avgTools.toFixed(0) }}</td>
            <td>{{ num(r.avgToolTokens) }}</td>
            <td>{{ num(r.avgInputTokens) }}</td>
            <td>{{ r.cacheHitPct.toFixed(1) }}%</td>
            <td>{{ r.costPer1k.toFixed(1) }}</td>
            <td>{{ r.churnPer1k.toFixed(0) }}</td>
            <td>{{ r.avgMs }} ms</td>
          </tr>
        </tbody>
      </table>
      <p class="note">
        “误伤”是调错了工具(比如要查退款单调了撤销);“缺失”是手里根本没有这个工具,模型老实说了。
        前者比后者贵得多 —— 它可能已经把钱动了。
      </p>
    </div>

    <div class="grid">
      <div class="panel">
        <h2>表 2 · K 值扫描</h2>
        <table>
          <thead>
            <tr>
              <th>K</th>
              <th>召回</th>
              <th>工具 tok</th>
              <th>成功率</th>
              <th>误伤</th>
              <th>元/千轮</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in kRows" :key="r.k">
              <td>{{ r.k }}</td>
              <td>{{ pct(r.recall) }}</td>
              <td>{{ num(r.avgToolTokens) }}</td>
              <td>{{ pct(r.successRate) }}</td>
              <td>{{ r.harmful }}</td>
              <td>
                <div style="display: flex; align-items: center; gap: 6px; justify-content: flex-end">
                  <span>{{ r.costPer1k.toFixed(1) }}</span>
                  <span
                    :style="{
                      display: 'inline-block',
                      height: '8px',
                      width: (r.costPer1k / kMaxCost) * 70 + 'px',
                      background: 'var(--k-tool)',
                      borderRadius: '2px'
                    }"
                  ></span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
        <p class="note">召回在 K=8 就到顶了;再往上加的每 1000 token,买到的只有误伤。</p>
      </div>

      <div class="panel">
        <h2>表 3 · 工具集变更率</h2>
        <table>
          <thead>
            <tr>
              <th>变更率</th>
              <th>命中</th>
              <th>平均输入</th>
              <th>元/千轮</th>
              <th>延迟</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in churn" :key="r.churnRate">
              <td>{{ pct(r.churnRate, 0) }}</td>
              <td>{{ r.cacheHitPct.toFixed(1) }}%</td>
              <td>{{ num(r.avgUncachedTokens) }}</td>
              <td>
                <div style="display: flex; align-items: center; gap: 6px; justify-content: flex-end">
                  <span>{{ r.costPer1k.toFixed(1) }}</span>
                  <span
                    :style="{
                      display: 'inline-block',
                      height: '8px',
                      width: (r.costPer1k / churnMaxCost) * 70 + 'px',
                      background: 'var(--bad)',
                      borderRadius: '2px'
                    }"
                  ></span>
                </div>
              </td>
              <td>{{ r.avgMs }} ms</td>
            </tr>
          </tbody>
        </table>
        <p class="note">固定 8 个工具、只让最后一个以概率 p 变。p=100% 时省下的 token 一分钱没省下来。</p>
      </div>
    </div>

    <div class="panel">
      <h2>表 4 · 模糊追问占比 → 核心集的回本点</h2>
      <table>
        <thead>
          <tr>
            <th>模糊追问占比</th>
            <th>T2 成功率</th>
            <th>T2 误伤</th>
            <th>T2 缺失</th>
            <th>T2 元/千轮</th>
            <th>T6 成功率</th>
            <th>T6 误伤</th>
            <th>T6 缺失</th>
            <th>T6 元/千轮</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in vague" :key="r.vagueRate">
            <td>{{ pct(r.vagueRate, 0) }}</td>
            <td>{{ pct(r.ragSuccess) }}</td>
            <td>{{ r.ragHarmful }}</td>
            <td>{{ r.ragAbsent }}</td>
            <td>{{ r.ragCost.toFixed(1) }}</td>
            <td :style="{ color: r.coreSuccess > r.ragSuccess ? 'var(--good)' : 'var(--ink-3)' }">
              {{ pct(r.coreSuccess) }}
            </td>
            <td>{{ r.coreHarmful }}</td>
            <td>{{ r.coreAbsent }}</td>
            <td>{{ r.coreCost.toFixed(1) }}</td>
          </tr>
        </tbody>
      </table>
      <p class="note">
        T2 = 纯检索 top8 + id 序;T6 = 核心 12 + top6 + 粘性 + 重试。
        模糊追问占 5% 时,核心集纯粹是税;占到 35%,它是唯一能兜住“刚才那个”的东西。
      </p>
    </div>
  </div>
</template>
