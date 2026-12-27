<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  api,
  fmtSec,
  type CloseRow,
  type QuietRow,
  type ReplayResult,
  type RuleInfo,
  type SealRow,
  type ShapeInfo,
  type TombRow,
  type Verdict
} from './api'

type Tab = 'close' | 'seal' | 'quiet' | 'tomb' | 'replay'

const tab = ref<Tab>('close')
const err = ref('')

const close = ref<CloseRow[]>([])
const seal = ref<SealRow[]>([])
const quiet = ref<QuietRow[]>([])
const tomb = ref<TombRow[]>([])
const shapes = ref<ShapeInfo[]>([])
const rules = ref<RuleInfo[]>([])

function tone(v: Verdict): string {
  if (v === 'SAFE') return 'ok'
  if (v === 'PREMATURE') return 'bad'
  return 'warn'
}

function closeRate(r: CloseRow): number {
  return Math.round(((r.premature + r.hung) / 10) * 10) / 10
}

onMounted(async () => {
  try {
    const r = await Promise.all([
      api.close(),
      api.seal(),
      api.quiet(),
      api.tombstone(),
      api.shapes(),
      api.rules()
    ])
    close.value = r[0]
    seal.value = r[1]
    quiet.value = r[2]
    tomb.value = r[3]
    shapes.value = r[4]
    rules.value = r[5]
  } catch (e) {
    err.value = String(e)
  }
})

/* ---------------- 交互回放 ---------------- */
const rShape = ref('K3_ZOMBIE')
const rRule = ref('G3_RECONCILE')
const rAttempt = ref(0)
const result = ref<ReplayResult | null>(null)
const busy = ref(false)

const maxAttempt = computed(() => {
  const s = shapes.value.find((x) => x.id === rShape.value)
  return s ? Math.min(25, s.weight * 10) : 1
})

async function runReplay() {
  busy.value = true
  err.value = ''
  try {
    result.value = await api.replay(rShape.value, rRule.value, Number(rAttempt.value))
  } catch (e) {
    err.value = String(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="app">
    <header class="top">
      <div>
        <h1>遗留排空通道什么时候能关</h1>
        <p class="sub">队列为空 ≠ 真的空了：判空口径 · 封口 · 静默窗 vs 逐笔销账 · 墓碑保留期</p>
      </div>
      <span class="tag">Day 16 · Java 17 + Spring Boot 3 + Vue 3</span>
    </header>

    <nav class="tabs">
      <button :class="{ on: tab === 'close' }" @click="tab = 'close'">表 1 · 六档判空口径</button>
      <button :class="{ on: tab === 'seal' }" @click="tab = 'seal'">表 2 · 封口策略</button>
      <button :class="{ on: tab === 'quiet' }" @click="tab = 'quiet'">表 3 · 静默窗 vs 逐笔销账</button>
      <button :class="{ on: tab === 'tomb' }" @click="tab = 'tomb'">表 4 · 墓碑保留期</button>
      <button :class="{ on: tab === 'replay' }" @click="tab = 'replay'">交互回放</button>
    </nav>

    <div v-if="err" class="err">{{ err }}</div>

    <!-- 表 1 -->
    <section v-if="tab === 'close'" class="panel">
      <h2>表 1 · 六档判空口径 × 1,000 个待回收版本</h2>
      <p class="lead">每个版本恰好带着一笔「最后的在途调用」。六档口径面对同一批版本、同一组时间参数，只换「判空时看了哪几本账」。</p>
      <div style="overflow-x: auto">
        <table>
          <thead>
            <tr>
              <th>口径</th>
              <th>名称 / 比上一档多看了什么</th>
              <th class="num">误关</th>
              <th class="num">安全</th>
              <th class="num">挂死</th>
              <th style="min-width: 150px">失手率</th>
              <th class="num">平均关闭</th>
              <th class="num">p95 关闭</th>
              <th>误关漏掉的形态</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in close" :key="r.code">
              <td class="mono"><b>{{ r.code }}</b></td>
              <td>
                <b>{{ r.name }}</b>
                <div class="small">{{ r.adds }}</div>
              </td>
              <td class="num"><span class="badge" :class="r.premature > 0 ? 'bad' : 'ok'">{{ r.premature }}</span></td>
              <td class="num">{{ r.safe }}</td>
              <td class="num">
                <span v-if="r.hung > 0" class="badge warn">{{ r.hung }}</span>
                <span v-else class="small">0</span>
              </td>
              <td>
                <div class="bar" :class="{ bad: r.premature + r.hung > 0 }"><i :style="{ width: closeRate(r) + '%' }"></i></div>
                <span class="small mono">{{ ((r.premature + r.hung) / 10).toFixed(1) }}%</span>
              </td>
              <td class="num mono">{{ fmtSec(r.meanSec) }}</td>
              <td class="num mono">{{ fmtSec(r.p95Sec) }}</td>
              <td class="small">{{ r.forms || '—' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="legend">
        <span v-for="s in shapes" :key="s.id" :title="s.desc">{{ s.code }} {{ s.label }} {{ s.weight }}%</span>
      </div>
      <p class="hint">G0 只看队列：88% 的版本关早了；一路加账，G4 逐笔销账只剩账外调用（10%）；G5 加上写前意图与 24h 静默窗才是 0 误关。注意 G4 平均 4.3 分钟，比等回调（G2，20.6 分钟）和重查两次（G3，1.8 小时）都快。</p>
    </section>

    <!-- 表 2 -->
    <section v-if="tab === 'seal'" class="panel">
      <h2>表 2 · 封口策略：排空通道还接不接新单（1,000 个版本，观察 30 天）</h2>
      <p class="lead">旧客户端还在按衰减的速率打过来。排空通道继续接新单，「排空」就是一场追逐战：每接一单，终点往后推一截。</p>
      <table>
        <thead>
          <tr>
            <th>档</th>
            <th>策略</th>
            <th>宽限</th>
            <th class="num">30 天未排空</th>
            <th style="min-width: 120px">占比</th>
            <th class="num">平均持有</th>
            <th class="num">p95 持有</th>
            <th class="num">排空期新收单 / 版</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in seal" :key="r.code">
            <td class="mono"><b>{{ r.code }}</b></td>
            <td>{{ r.label }}</td>
            <td class="mono">{{ r.grace }}</td>
            <td class="num">{{ r.notDrained }} / {{ r.total }}</td>
            <td>
              <div class="bar" :class="{ bad: r.notDrainedPct > 1 }"><i :style="{ width: Math.min(100, r.notDrainedPct * 4) + '%' }"></i></div>
              <span class="small mono">{{ r.notDrainedPct.toFixed(1) }}%</span>
            </td>
            <td class="num">{{ r.meanDays.toFixed(2) }} 天</td>
            <td class="num">{{ r.p95Days.toFixed(2) }} 天</td>
            <td class="num"><span class="badge" :class="r.meanNewCalls > 1 ? 'warn' : 'ok'">{{ r.meanNewCalls.toFixed(2) }}</span></td>
          </tr>
        </tbody>
      </table>
      <p class="hint">不封口：22.6% 的版本 30 天都排不空；宽限 24 小时：平均多持有 5 倍（3.29 天 vs 0.59 天）；立即封口：只排原始存量。</p>
    </section>

    <!-- 表 3 -->
    <section v-if="tab === 'quiet'" class="panel">
      <h2>表 3 · 静默窗口扫描 vs 逐笔销账（1,000 个版本）</h2>
      <p class="lead">固定 G2 之后「看起来空了」。从最后一次可见活动起再静默 W 小时就关 —— 这条规则接得住那些不在任何计数器里的尾巴吗？</p>
      <table>
        <thead>
          <tr>
            <th>编号</th>
            <th>规则</th>
            <th>窗口</th>
            <th class="num">误关</th>
            <th style="min-width: 150px">误关率</th>
            <th class="num">平均关闭</th>
            <th class="num">p95 关闭</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in quiet" :key="r.code">
            <td class="mono"><b>{{ r.code }}</b></td>
            <td>{{ r.label }}</td>
            <td class="mono">{{ r.window }}</td>
            <td class="num">{{ r.premature }}</td>
            <td>
              <div class="bar" :class="{ bad: r.premature > 0 }"><i :style="{ width: r.prematurePct + '%' }"></i></div>
              <span class="small mono">{{ r.prematurePct.toFixed(1) }}%</span>
            </td>
            <td class="num mono">{{ fmtSec(r.meanSec) }}</td>
            <td class="num mono">{{ fmtSec(r.p95Sec) }}</td>
          </tr>
        </tbody>
      </table>
      <p class="hint">静默窗从 1h 拉到 30 天（720 倍），误关从 25.6% 降到 0，平均关闭也从 1.3 小时涨到 30 天；逐笔销账不等静默，4.3 分钟关完、误关只来自账外；加上写前意图与 24h 静默窗，1 天、0 误关。</p>
    </section>

    <!-- 表 4 -->
    <section v-if="tab === 'tomb'" class="panel">
      <h2>表 4 · 墓碑保留期 × 三类迟到残余（1,000 个已关闭版本）</h2>
      <p class="lead">排空通道关了，残余不会跟着消失：通道回调会迟到，没升级的客户端会重试，审计会翻旧账。墓碑删早了，这些残余就只剩一个 404。</p>
      <div style="overflow-x: auto">
        <table>
          <thead>
            <tr>
              <th>编号</th>
              <th>保留期</th>
              <th class="num">残余</th>
              <th class="num">接住</th>
              <th class="num">404</th>
              <th style="min-width: 150px">接住率</th>
              <th class="num">受影响版本</th>
              <th class="num">迟到回调</th>
              <th class="num">旧客户端重试</th>
              <th class="num">审计回查</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in tomb" :key="r.code">
              <td class="mono"><b>{{ r.code }}</b></td>
              <td>{{ r.label }}</td>
              <td class="num">{{ r.total }}</td>
              <td class="num">{{ r.caught }}</td>
              <td class="num"><span class="badge" :class="r.lost > 0 ? 'bad' : 'ok'">{{ r.lost }}</span></td>
              <td>
                <div class="bar"><i :style="{ width: r.caughtPct + '%' }"></i></div>
                <span class="small mono">{{ r.caughtPct.toFixed(1) }}%</span>
              </td>
              <td class="num"><span class="badge mute">{{ r.affectedVersions }} / 1000</span></td>
              <td class="num mono">{{ r.cbCaught }}/{{ r.cbTotal }}</td>
              <td class="num mono">{{ r.retryCaught }}/{{ r.retryTotal }}</td>
              <td class="num mono">{{ r.auditCaught }}/{{ r.auditTotal }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="hint">关完就删：2,476 笔残余全 404，904 个版本受影响；留 30 天仍有 566 笔 404（416 个版本）；90 天 363 笔；365 天 147 笔且全是审计回查 —— 回调与旧客户端重试 365 天内已清零。</p>
    </section>

    <!-- 交互回放 -->
    <section v-if="tab === 'replay'" class="panel">
      <h2>交互回放 · 选一种最后的在途调用和一档口径，看这次关闭怎么收场</h2>
      <p class="lead">每一行都来自后端的确定性模拟：世界线（真相）、口径看到什么、何时关闭、关后有没有事件落地。</p>
      <div class="form">
        <div class="field">
          <label>最后的在途调用（形态）</label>
          <select v-model="rShape">
            <option v-for="s in shapes" :key="s.id" :value="s.id">{{ s.code }} · {{ s.label }}（{{ s.weight }}%）</option>
          </select>
        </div>
        <div class="field">
          <label>判空口径</label>
          <select v-model="rRule">
            <option v-for="r in rules" :key="r.id" :value="r.id">{{ r.code }} · {{ r.label }}</option>
          </select>
        </div>
        <div class="field">
          <label>换一个同形态的版本</label>
          <select v-model.number="rAttempt">
            <option v-for="n in maxAttempt" :key="n" :value="n - 1">第 {{ n }} 个</option>
          </select>
        </div>
        <button class="primary" :disabled="busy" @click="runReplay">{{ busy ? '跑……' : '跑一次' }}</button>
      </div>

      <template v-if="result">
        <div class="result-head">
          <span class="badge" :class="tone(result.verdict)">{{ result.verdictLabel }}</span>
          <span class="big">{{ result.closeText }}</span>
          <span class="small">关闭时刻（从封口起）</span>
          <span v-if="result.verdict === 'PREMATURE'" class="small">漏掉的事件在 {{ result.missedText }} 落地 · {{ result.missedForm }}</span>
        </div>
        <pre class="trace">{{ result.trace.join('\n') }}</pre>
        <div class="chips">
          <span class="chip">形态 {{ result.shape.slice(0, 2) }} {{ result.shapeLabel }}</span>
          <span class="chip">口径 {{ result.rule.slice(0, 2) }} {{ result.ruleLabel }}</span>
          <span class="chip">关闭于 {{ result.closeText }}</span>
        </div>
      </template>
      <p v-else class="hint">提示：先试 K3 僵尸 × G3（重查两次 → 误关），再换 G4（同键重放 → 安全关闭）；试试 K5 等回调 × G2 的第 4 个版本（回调丢失 → 挂死）；最后试 K6 账外 × G4（仍误关）和 G5（安全关闭）。</p>
    </section>
  </div>
</template>
