<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  api,
  type BlockView,
  type GrayRow,
  type RetentionRow,
  type RolloutRow,
  type WindowRow
} from './api'

type Tab = 'rollout' | 'retention' | 'window' | 'gray' | 'block'

const tab = ref<Tab>('rollout')
const err = ref('')
const loaded = ref(0)

const rows = ref<RolloutRow[]>([])
const retention = ref<RetentionRow[]>([])
const windows = ref<WindowRow[]>([])
const grays = ref<GrayRow[]>([])

const layout = ref('FROZEN_DEPRECATED_TAIL')
const tombstone = ref(true)
const version = ref(1)
const seed = ref(42)
const block = ref<BlockView | null>(null)

const maxCost = computed(() => Math.max(1, ...rows.value.map((r) => r.costPer1k)))

function yuan(v: number): string {
  return v.toFixed(2)
}

function pct(v: number): string {
  return v.toFixed(1) + '%'
}

async function loadBlock() {
  try {
    block.value = await api.block(version.value, layout.value, tombstone.value, seed.value)
  } catch (e) {
    err.value = String(e)
  }
}

onMounted(async () => {
  try {
    const h = await api.health()
    loaded.value = h.versions
    const [r, t, w, g] = await Promise.all([
      api.rollout(),
      api.retention(),
      api.window(),
      api.gray()
    ])
    rows.value = r
    retention.value = t
    windows.value = w
    grays.value = g
    await loadBlock()
  } catch (e) {
    err.value = String(e)
  }
})

watch([version, layout, tombstone], loadBlock)
</script>

<template>
  <div class="app">
    <header class="top">
      <div>
        <h1>工具集版本化控制台</h1>
        <p class="sub">一次工具块变更,到底谁付钱 · Day 13 · Spring Cloud 网关强制钉版本</p>
      </div>
      <div class="badge"><span class="dot"></span> 已发布 v0 - v{{ loaded }}</div>
    </header>

    <nav class="tabs">
      <button :class="{ on: tab === 'rollout' }" @click="tab = 'rollout'">发布阶梯</button>
      <button :class="{ on: tab === 'retention' }" @click="tab = 'retention'">变更账单</button>
      <button :class="{ on: tab === 'window' }" @click="tab = 'window'">发布窗口</button>
      <button :class="{ on: tab === 'gray' }" @click="tab = 'gray'">灰度</button>
      <button :class="{ on: tab === 'block' }" @click="tab = 'block'">前缀查看器</button>
    </nav>

    <p v-if="err" class="err">{{ err }}</p>

    <section v-if="tab === 'rollout'" class="panel">
      <h2>七种发布策略 · 60 天 / 每天 10,000 轮 / 6,000 活会话</h2>
      <p class="hint">
        每一行只比上一行多开一个开关。钱这一列只有三档 —— 因为它只有一个开关在省钱。
      </p>
      <table>
        <thead>
          <tr>
            <th>策略</th>
            <th>发布</th>
            <th>命中</th>
            <th>元 / 千轮</th>
            <th style="width: 140px">成本</th>
            <th>pin 错</th>
            <th>并存版本</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in rows" :key="r.name">
            <td>{{ r.name }}</td>
            <td class="num">{{ r.releases }}</td>
            <td class="num">{{ pct(r.hitPct) }}</td>
            <td class="num">{{ yuan(r.costPer1k) }}</td>
            <td>
              <div class="bar" :class="{ warn: r.costPer1k > 40 }">
                <i :style="{ width: (r.costPer1k / maxCost) * 100 + '%' }"></i>
              </div>
            </td>
            <td class="num">
              <span v-if="r.pinErr > 0" class="tag bad">{{ r.pinErr }}</span>
              <span v-else>0</span>
            </td>
            <td class="num">{{ r.maxVersions }}</td>
          </tr>
        </tbody>
      </table>
      <p class="hint" style="margin-top: 12px">
        价格模型:输入 12 元 / 百万 token,缓存命中按 1/10 计,输出 36 元 / 百万。
        pin 错 = 钉在老版本的会话调了一个已经被删掉的工具,线上表现是一次 500。
      </p>
    </section>

    <section v-if="tab === 'retention'" class="panel">
      <h2>一次变更之后,你的工具块还剩多少</h2>
      <p class="hint">60 次真实变更的平均。保留率 = 这次变更之后,还能按缓存价计费的那部分前缀。</p>
      <table>
        <thead>
          <tr>
            <th>变更类型</th>
            <th>次数</th>
            <th>L0 版本号在前</th>
            <th>L1 版本号在尾</th>
            <th>L2 + 冻结纪律</th>
            <th>L3 + 弃用区</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in retention" :key="r.type">
            <td>{{ r.type }}</td>
            <td class="num">{{ r.count }}</td>
            <td class="num">{{ pct(r.l0 * 100) }}</td>
            <td class="num">{{ pct(r.l1 * 100) }}</td>
            <td class="num">{{ pct(r.l2 * 100) }}</td>
            <td class="num">{{ pct(r.l3 * 100) }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="tab === 'window'" class="panel">
      <h2>发布窗口:攒几天发一次</h2>
      <p class="hint">同一批 60 个改动,按窗口攒起来发。钉版本那一半是平的 —— 这就是重点。</p>
      <table>
        <thead>
          <tr>
            <th>窗口</th>
            <th>钉版本</th>
            <th>发布次数</th>
            <th>命中</th>
            <th>元 / 千轮</th>
            <th>发布期命中</th>
            <th>平均等待</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(r, i) in windows" :key="i">
            <td>{{ r.batchDays }} 天</td>
            <td>
              <span class="tag" :class="{ on: r.pin }">{{ r.pin ? '是' : '否' }}</span>
            </td>
            <td class="num">{{ r.releases }}</td>
            <td class="num">{{ pct(r.hitPct) }}</td>
            <td class="num">{{ yuan(r.costPer1k) }}</td>
            <td class="num">{{ pct(r.deployHitPct) }}</td>
            <td class="num">{{ r.avgWaitDays }} 天</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="tab === 'gray'" class="panel">
      <h2>灰度比例 × 是否钉版本</h2>
      <p class="hint">
        钉版本的会话在灰度期只是"两批人各用各的版本";不钉版本的会话会被摇来摇去,
        每摇一次,它前面攒的历史全部作废。
      </p>
      <table>
        <thead>
          <tr>
            <th>灰度比例</th>
            <th>钉版本</th>
            <th>命中</th>
            <th>元 / 千轮</th>
            <th>pin 错</th>
            <th>并存版本</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(r, i) in grays" :key="i">
            <td>{{ r.grayPct }}%</td>
            <td>
              <span class="tag" :class="{ on: r.pin, bad: !r.pin }">{{ r.pin ? '是' : '否' }}</span>
            </td>
            <td class="num">{{ pct(r.hitPct) }}</td>
            <td class="num">{{ yuan(r.costPer1k) }}</td>
            <td class="num">{{ r.pinErr }}</td>
            <td class="num">{{ r.maxVersions }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="tab === 'block'" class="panel">
      <h2>前缀查看器:点一下版本 +1,看前缀断在哪</h2>
      <p class="hint">
        段序就是缓存命中的顺序。key 是链式指纹 —— 前面变一个字节,后面内容没变也不可达。
      </p>

      <div class="controls">
        <label>
          排布
          <select v-model="layout">
            <option value="VERSION_FIRST">L0 版本号在最前</option>
            <option value="VERSION_TAIL">L1 版本号在尾</option>
            <option value="FROZEN_CONTRACT">L2 + 冻结纪律</option>
            <option value="FROZEN_DEPRECATED_TAIL">L3 + 弃用区</option>
          </select>
        </label>
        <label>
          墓碑
          <select v-model="tombstone">
            <option :value="true">留(可调)</option>
            <option :value="false">不留(即删)</option>
          </select>
        </label>
        <label>版本 v{{ version }} <input v-model.number="version" type="range" min="0" max="60" /></label>
        <label>会话种子 {{ seed }} <input v-model.number="seed" type="range" min="1" max="999" /></label>
      </div>

      <div v-if="block" class="kpis">
        <div class="kpi">
          <div class="k">与上一版的公共前缀</div>
          <div class="v">{{ block.commonPrefixWithPrevious }} <small>tok</small></div>
        </div>
        <div class="kpi">
          <div class="k">工具块总量</div>
          <div class="v">{{ block.totalTokens }} <small>tok</small></div>
        </div>
        <div class="kpi">
          <div class="k">冻结点</div>
          <div class="v">{{ block.frozenTokens }} <small>tok</small></div>
        </div>
        <div class="kpi">
          <div class="k">冻结点指纹</div>
          <div class="v" style="font-size: 14px">{{ block.frozenDigest }}</div>
        </div>
      </div>

      <div class="segs">
        <span
          v-for="(s, i) in block?.segments ?? []"
          :key="i"
          class="seg"
          :class="{ version: s.kind === 'VERSION', deprecated: s.kind === 'DEPRECATED' }"
          :title="s.key + ' · ' + s.tokens + ' tok'"
        >
          {{ s.key }} · {{ s.tokens }}
        </span>
      </div>

      <p class="hint">
        保留率 {{ block ? ((block.commonPrefixWithPrevious / Math.max(1, block.totalTokens)) * 100).toFixed(1) : '0' }}%
        · 剩下的部分这一轮要按原价重算。
      </p>
    </section>

    <footer class="foot">数据现场计算 · 复现命令 mvn -o -pl toolver-core test -Dtest=ReportTest</footer>
  </div>
</template>
