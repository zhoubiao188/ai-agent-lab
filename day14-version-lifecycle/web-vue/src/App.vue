<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  api,
  type LeaseRow,
  type LifecycleRow,
  type SensitivityRow,
  type SimReq,
  type Timeline
} from './api'

type Tab = 'ladder' | 'migration' | 'lease' | 'timeline' | 'sim'

const tab = ref<Tab>('ladder')
const err = ref('')

const ladder = ref<LifecycleRow[]>([])
const migration = ref<LifecycleRow[]>([])
const lease = ref<LeaseRow[]>([])
const sensitivity = ref<SensitivityRow[]>([])

const policy = ref('P3')
const timeline = ref<Timeline | null>(null)
const selected = ref<number | null>(null)

const form = ref<SimReq>({
  idleTtlHours: 168,
  maxLifetimeHours: 168,
  migration: 'CHECKPOINT',
  lazy: true,
  gc: true,
  graceHours: 24,
  rollbackHours: 24,
  leaseHours: 0
})
const simResult = ref<LifecycleRow | null>(null)
const simBusy = ref(false)

const maxTotal = computed(() => Math.max(1, ...ladder.value.map((r) => r.totalYuanPerDay)))
const minTotal = computed(() =>
  Math.min(...ladder.value.map((r) => r.totalYuanPerDay))
)
const maxHold = computed(() => Math.max(1, ...ladder.value.map((r) => r.holdYuanPerDay)))

function pct(v: number): string {
  return v.toFixed(1) + '%'
}
function num(v: number, d = 2): string {
  return v.toFixed(d)
}
function hourToDay(h: number | null): string {
  if (h === null) return '—'
  return `D${Math.floor(h / 24)} + ${h % 24}h`
}

async function loadTimeline() {
  try {
    timeline.value = await api.timeline(policy.value)
    selected.value = null
  } catch (e) {
    err.value = String(e)
  }
}

const selectedView = computed(() => {
  if (!timeline.value || selected.value === null) return null
  return timeline.value.versions.find((v) => v.version === selected.value) ?? null
})

async function runSim() {
  simBusy.value = true
  err.value = ''
  try {
    simResult.value = await api.simulate(form.value)
  } catch (e) {
    err.value = String(e)
  } finally {
    simBusy.value = false
  }
}

onMounted(async () => {
  try {
    const [l, m, le, s] = await Promise.all([
      api.ladder(),
      api.migration(),
      api.lease(),
      api.sensitivity()
    ])
    ladder.value = l
    migration.value = m
    lease.value = le
    sensitivity.value = s
    await loadTimeline()
  } catch (e) {
    err.value = String(e)
  }
})

watch(policy, loadTimeline)
</script>

<template>
  <div class="app">
    <header class="top">
      <div>
        <h1>工具版本的生命周期</h1>
        <p class="sub">钉住的版本,什么时候可以回收 · Day 14 · Spring Cloud 网关租约 + 410 迁移</p>
      </div>
      <div class="badge"><span class="dot"></span> 90 天 · 6,000 会话槽位 · 每天 1 万轮</div>
    </header>

    <nav class="tabs">
      <button :class="{ on: tab === 'ladder' }" @click="tab = 'ladder'">寿命阶梯</button>
      <button :class="{ on: tab === 'migration' }" @click="tab = 'migration'">迁移方式</button>
      <button :class="{ on: tab === 'lease' }" @click="tab = 'lease'">租约扫描</button>
      <button :class="{ on: tab === 'timeline' }" @click="tab = 'timeline'">版本台账</button>
      <button :class="{ on: tab === 'sim' }" @click="tab = 'sim'">调参</button>
    </nav>

    <p v-if="err" class="err">{{ err }}</p>

    <section v-if="tab === 'ladder'" class="panel">
      <h2>寿命阶梯:靠什么把版本送走</h2>
      <p class="hint">
        所有行都开着 7 天空闲过期 + 回收(宽限 24h、回滚窗口 24h)。P0 不设最长寿命;
        P1~P5 只改最长寿命;P6~P8 只用空闲过期。合计/天 = token 账单 + 6 元/版本·天 × 平均并存版本。
      </p>
      <table>
        <thead>
          <tr>
            <th>策略</th>
            <th>命中</th>
            <th>元/千轮</th>
            <th>其中迁移</th>
            <th>迁移/千</th>
            <th>截断</th>
            <th>峰值版</th>
            <th>版本·天</th>
            <th>僵尸·天</th>
            <th>持有/天</th>
            <th>token/天</th>
            <th style="width: 130px">合计/天</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in ladder" :key="r.name" :class="{ sel: r.totalYuanPerDay === minTotal }">
            <td>{{ r.name }}</td>
            <td class="num">{{ pct(r.hitPct) }}</td>
            <td class="num">{{ num(r.costPer1k) }}</td>
            <td class="num">{{ num(r.extraPer1k) }}</td>
            <td class="num">{{ num(r.migrationsPer1k, 1) }}</td>
            <td class="num">
              <span v-if="r.coldStarts > 1000" class="tag bad">{{ r.coldStarts }}</span>
              <span v-else>{{ r.coldStarts }}</span>
            </td>
            <td class="num">{{ r.peakVersions }}</td>
            <td class="num">{{ r.versionDays.toFixed(0) }}</td>
            <td class="num">{{ r.zombieDays.toFixed(0) }}</td>
            <td class="num">{{ r.holdYuanPerDay.toFixed(0) }}</td>
            <td class="num">{{ r.tokenYuanPerDay.toFixed(0) }}</td>
            <td>
              <div class="total-cell">
                <div class="bar" :class="{ warn: r.totalYuanPerDay === maxTotal }">
                  <i :style="{ width: (r.totalYuanPerDay / maxTotal) * 100 + '%' }"></i>
                </div>
                <span class="num">{{ r.totalYuanPerDay.toFixed(0) }}</span>
              </div>
            </td>
          </tr>
        </tbody>
      </table>

      <h3 style="margin: 22px 0 6px; font-size: 14px">最优点由持有成本决定:一个热版本一天养它多少钱</h3>
      <table>
        <thead>
          <tr>
            <th>持有元/版本·天</th>
            <th>最该选的寿命</th>
            <th>平均并存版本</th>
            <th>token 元/天</th>
            <th>合计元/天</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="s in sensitivity" :key="s.holdYuanPerVersionDay">
            <td class="num">{{ s.holdYuanPerVersionDay.toFixed(0) }}</td>
            <td>{{ s.best }}</td>
            <td class="num">{{ num(s.avgVersions, 1) }}</td>
            <td class="num">{{ s.tokenYuanPerDay.toFixed(0) }}</td>
            <td class="num">{{ s.totalYuanPerDay.toFixed(0) }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="tab === 'migration'" class="panel">
      <h2>迁移方式:被赶走的会话怎么搬家</h2>
      <p class="hint">
        最长寿命固定 3 天、空闲过期 7 天。惰性 = 到期只打标记,下一个回合才搬;立即 = 到期就在后台搬并预热一次。
      </p>
      <table>
        <thead>
          <tr>
            <th>方式</th>
            <th>迁移/千轮</th>
            <th>白迁</th>
            <th>迁移元/千轮</th>
            <th>上下文保留</th>
            <th>截断</th>
            <th>峰值版</th>
            <th>token/天</th>
            <th>持有/天</th>
            <th>合计/天</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in migration" :key="r.name">
            <td>{{ r.name }}</td>
            <td class="num">{{ num(r.migrationsPer1k, 1) }}</td>
            <td class="num">
              <span v-if="r.wastedMigrations > 0" class="tag bad">{{ r.wastedMigrations }}</span>
              <span v-else>0</span>
            </td>
            <td class="num">{{ num(r.extraPer1k) }}</td>
            <td class="num">{{ pct(r.contextKeptPct) }}</td>
            <td class="num">{{ r.coldStarts }}</td>
            <td class="num">{{ r.peakVersions }}</td>
            <td class="num">{{ r.tokenYuanPerDay.toFixed(0) }}</td>
            <td class="num">{{ r.holdYuanPerDay.toFixed(0) }}</td>
            <td class="num"><b>{{ r.totalYuanPerDay.toFixed(0) }}</b></td>
          </tr>
        </tbody>
      </table>
      <p class="hint" style="margin-top: 12px">
        硬切:新版本上开空会话,历史清零。检查点:把旧历史压成 800 token 摘要带进新版本,多一次摘要调用。
        白迁 = 迁移对象在迁移之后再没有任何回合 —— 立即迁移独有的浪费。
      </p>
    </section>

    <section v-if="tab === 'lease'" class="panel">
      <h2>租约扫描:GC 看不到会话,只能看租约</h2>
      <p class="hint">
        基线:空闲过期 7d + 最长寿命 3d + 检查点·惰性,只换租约时长。误回收 = 会话还在,版本却被 GC 收了,回来时吃一个 410。
      </p>
      <table>
        <thead>
          <tr>
            <th>租约</th>
            <th>误回收</th>
            <th>峰值版</th>
            <th>平均版</th>
            <th>回收延迟</th>
            <th>僵尸·天</th>
            <th>上下文保留</th>
            <th>合计/天</th>
            <th>命中</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in lease" :key="r.leaseHours" :class="{ sel: r.misReclaims === 0 && r.leaseHours <= 48 }">
            <td>{{ r.leaseHours }}h</td>
            <td class="num">
              <span v-if="r.misReclaims > 0" class="tag bad">{{ r.misReclaims }}</span>
              <span v-else class="tag on">0</span>
            </td>
            <td class="num">{{ r.peakVersions }}</td>
            <td class="num">{{ num(r.avgVersions, 1) }}</td>
            <td class="num">{{ num(r.medianDelayHours, 1) }}h</td>
            <td class="num">{{ r.zombieDays.toFixed(0) }}</td>
            <td class="num">{{ pct(r.contextKeptPct) }}</td>
            <td class="num">{{ r.totalYuanPerDay.toFixed(0) }}</td>
            <td class="num">{{ pct(r.hitPct) }}</td>
          </tr>
        </tbody>
      </table>
      <p class="hint" style="margin-top: 12px">
        回收延迟 = 版本最后一次有有效 pin 到被回收,永远是宽限期 24h + 1。租约只决定 activePins 什么时候归零。
      </p>
    </section>

    <section v-if="tab === 'timeline'" class="panel">
      <h2>版本台账:一个版本从发布到回收的一生</h2>
      <p class="hint">点一个方块看细节。绿色 = 测量窗结束时还活着,灰色 = 已被回收。</p>

      <div class="controls">
        <label>
          策略
          <select v-model="policy">
            <option value="P0">P0 只靠空闲过期(不设最长寿命)</option>
            <option value="P3">P3 最长寿命 7d</option>
            <option value="P4">P4 最长寿命 3d</option>
            <option value="P5">P5 最长寿命 1d</option>
          </select>
        </label>
        <span v-if="timeline" class="tag on">峰值 {{ timeline.row.peakVersions }} 个版本</span>
        <span v-if="timeline" class="tag">平均 {{ num(timeline.row.avgVersions, 1) }}</span>
        <span v-if="timeline" class="tag bad">僵尸 {{ timeline.row.zombieDays.toFixed(0) }} 版本·天</span>
        <span v-if="timeline" class="tag">迁移 {{ num(timeline.row.migrationsPer1k, 1) }}/千轮</span>
      </div>

      <div v-if="timeline" class="life-grid">
        <button
          v-for="v in timeline.versions"
          :key="v.version"
          class="life-cell"
          :class="{
            alive: v.reclaimedHour === null,
            dead: v.reclaimedHour !== null,
            picked: selected === v.version
          }"
          :title="`v${v.version} · 峰值 pin ${v.peakPins} · ${v.reclaimedHour === null ? '仍存活' : '活了 ' + v.lifeHours + 'h'}`"
          @click="selected = v.version"
        >
          {{ v.version }}
        </button>
      </div>

      <div v-if="selectedView" class="kpis" style="margin-top: 16px">
        <div class="kpi">
          <div class="k">版本</div>
          <div class="v">v{{ selectedView.version }} <small>发布 {{ hourToDay(selectedView.releasedHour) }}</small></div>
        </div>
        <div class="kpi">
          <div class="k">峰值有效 pin</div>
          <div class="v">{{ selectedView.peakPins }} <small>个会话</small></div>
        </div>
        <div class="kpi">
          <div class="k">从它迁出</div>
          <div class="v">{{ selectedView.migratedOut }} <small>次</small></div>
        </div>
        <div class="kpi">
          <div class="k">寿命</div>
          <div class="v">
            {{ selectedView.lifeHours === null ? '仍存活' : selectedView.lifeHours + 'h' }}
            <small>{{ selectedView.reclaimedHour === null ? '' : hourToDay(selectedView.reclaimedHour) }}</small>
          </div>
        </div>
      </div>
    </section>

    <section v-if="tab === 'sim'" class="panel">
      <h2>调参:自己定一个生命周期策略</h2>
      <p class="hint">每次点击都会现场回放 90 天(约 1~2 秒)。</p>

      <div class="controls">
        <label>
          空闲过期 TTL
          <select v-model.number="form.idleTtlHours">
            <option :value="0">不过期</option>
            <option :value="12">12h</option>
            <option :value="24">24h</option>
            <option :value="72">3d</option>
            <option :value="168">7d</option>
            <option :value="336">14d</option>
          </select>
        </label>
        <label>
          最长寿命
          <select v-model.number="form.maxLifetimeHours">
            <option :value="0">不设上限</option>
            <option :value="24">1d</option>
            <option :value="72">3d</option>
            <option :value="168">7d</option>
            <option :value="336">14d</option>
            <option :value="720">30d</option>
          </select>
        </label>
        <label>
          迁移
          <select v-model="form.migration">
            <option value="CHECKPOINT">检查点</option>
            <option value="HARD">硬切</option>
          </select>
        </label>
        <label><input v-model="form.lazy" type="checkbox" /> 惰性迁移</label>
        <label><input v-model="form.gc" type="checkbox" /> 开启回收</label>
        <label>
          租约
          <select v-model.number="form.leaseHours">
            <option :value="0">不过期</option>
            <option :value="6">6h</option>
            <option :value="24">24h</option>
            <option :value="72">72h</option>
            <option :value="168">7d</option>
          </select>
        </label>
        <label>
          宽限
          <select v-model.number="form.graceHours">
            <option :value="0">0h</option>
            <option :value="24">24h</option>
            <option :value="72">72h</option>
          </select>
        </label>
        <label>
          回滚窗口
          <select v-model.number="form.rollbackHours">
            <option :value="0">0h</option>
            <option :value="24">24h</option>
            <option :value="72">72h</option>
          </select>
        </label>
        <button class="run" :disabled="simBusy" @click="runSim">
          {{ simBusy ? '跑……' : '跑一遍' }}
        </button>
      </div>

      <div v-if="simResult" class="kpis" style="grid-template-columns: repeat(6, minmax(0, 1fr))">
        <div class="kpi">
          <div class="k">合计元/天</div>
          <div class="v">{{ simResult.totalYuanPerDay.toFixed(0) }}</div>
        </div>
        <div class="kpi">
          <div class="k">token 元/千轮</div>
          <div class="v">{{ simResult.costPer1k.toFixed(2) }}</div>
        </div>
        <div class="kpi">
          <div class="k">命中</div>
          <div class="v">{{ simResult.hitPct.toFixed(1) }}%</div>
        </div>
        <div class="kpi">
          <div class="k">峰值版本</div>
          <div class="v">{{ simResult.peakVersions }}</div>
        </div>
        <div class="kpi">
          <div class="k">迁移/千轮</div>
          <div class="v">{{ simResult.migrationsPer1k.toFixed(1) }}</div>
        </div>
        <div class="kpi">
          <div class="k">僵尸·天</div>
          <div class="v">{{ simResult.zombieDays.toFixed(0) }}</div>
        </div>
      </div>
      <p v-if="simResult" class="hint" style="margin-top: 12px">
        截断 {{ simResult.coldStarts }} 次 · 误回收 {{ simResult.misReclaims }} 次 · 白迁 {{ simResult.wastedMigrations }} 次 ·
        上下文保留 {{ simResult.contextKeptPct.toFixed(1) }}% · 持有 {{ simResult.holdYuanPerDay.toFixed(0) }} 元/天
      </p>
    </section>

    <footer class="foot">
      Day 14 · 版本生命周期 · 6,000 会话槽位 / 每天 10,000 轮 / 输入 12 元每百万 token、命中按 1/10 计
    </footer>
  </div>
</template>
