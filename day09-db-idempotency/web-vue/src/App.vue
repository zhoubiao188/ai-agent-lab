<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { loadBench, runRace, type BenchRow, type RaceResponse } from './api'
import RacePanel from './components/RacePanel.vue'
import BenchTable from './components/BenchTable.vue'

const modes = [
  { value: 'A0_NAIVE', label: 'A0 裸执行' },
  { value: 'A1_MEMORY', label: 'A1 内存判重' },
  { value: 'A2_UNIQUE_INDEX', label: 'A2 唯一索引' },
  { value: 'A3_UNIQUE_RESULT', label: 'A3 唯一索引+结果' },
  { value: 'A4_FULL', label: 'A4 全量防线' }
]

const scenarios = [
  { value: 'S1', label: 'S1 同键重复(12 个同一幂等键)' },
  { value: 'S2', label: 'S2 异键同意图(12 个不同键)' },
  { value: 'S3', label: 'S3 已取消订单(12 个去付一张废单)' }
]

const mode = ref('A0_NAIVE')
const scenario = ref('S1')
const threads = ref(12)

const result = ref<RaceResponse | null>(null)
const running = ref(false)
const error = ref('')

const benchRows = ref<BenchRow[]>([])
const benchLoading = ref(false)

async function fire() {
  running.value = true
  error.value = ''
  try {
    result.value = await runRace(mode.value, scenario.value, threads.value)
  } catch (e) {
    error.value = String(e)
  } finally {
    running.value = false
  }
}

async function fetchBench() {
  benchLoading.value = true
  error.value = ''
  try {
    benchRows.value = await loadBench()
  } catch (e) {
    error.value = String(e)
  } finally {
    benchLoading.value = false
  }
}

onMounted(async () => {
  await fire()
})

function bad(v: number) {
  return v > 1.02
}
</script>

<template>
  <div class="wrap">
    <header>
      <h1>Day 09 · 幂等不在 if 里,在唯一索引和 WHERE 条件里</h1>
      <p>
        12 个请求同时打进来。选一个配置,看数据库最后变成了什么样:
        钱扣了几次、通知发了几条、订单状态对不对。
      </p>
    </header>

    <div class="card">
      <h2>1、选配置和剧本</h2>
      <div class="grid">
        <label class="field">
          幂等配置
          <select v-model="mode">
            <option v-for="m in modes" :key="m.value" :value="m.value">{{ m.label }}</option>
          </select>
        </label>
        <label class="field">
          并发剧本
          <select v-model="scenario">
            <option v-for="s in scenarios" :key="s.value" :value="s.value">{{ s.label }}</option>
          </select>
        </label>
        <label class="field">
          并发线程数
          <input v-model.number="threads" type="number" min="2" max="48" />
        </label>
        <label class="field">
          &nbsp;
          <button :disabled="running" @click="fire">{{ running ? '正在并发…' : '同时打进去' }}</button>
        </label>
      </div>
      <p v-if="error" class="err">{{ error }}</p>
    </div>

    <div v-if="result" class="card">
      <h2>2、数据库最后的样子</h2>
      <div class="stats">
        <div class="stat" :class="result.ledgerRows > 1 ? 'bad' : 'good'">
          <div class="k">账本行数</div>
          <div class="v">{{ result.ledgerRows }}</div>
        </div>
        <div class="stat" :class="bad(result.notifyRows) ? 'bad' : 'good'">
          <div class="k">通知条数</div>
          <div class="v">{{ result.notifyRows }}</div>
        </div>
        <div class="stat" :class="result.finalStatus === 'PAID' ? 'good' : 'warn'">
          <div class="k">订单最终状态</div>
          <div class="v" style="font-size: 16px">{{ result.finalStatus }}</div>
        </div>
        <div class="stat" :class="result.corrupted > 0 ? 'bad' : 'good'">
          <div class="k">状态错乱</div>
          <div class="v">{{ result.corrupted }}</div>
        </div>
        <div class="stat">
          <div class="k">耗时</div>
          <div class="v">{{ result.elapsedMillis }}<span style="font-size: 12px"> ms</span></div>
        </div>
      </div>

      <h2 style="margin-top: 18px">3、每个请求看到了什么</h2>
      <RacePanel :outcomes="result.outcomes" />
    </div>

    <div class="card">
      <h2>4、15 组评测(60 单 × 12 线程)</h2>
      <div class="grid" style="margin-bottom: 12px">
        <label class="field">
          &nbsp;
          <button :disabled="benchLoading" @click="fetchBench">
            {{ benchLoading ? '跑着…' : '跑一遍全表' }}
          </button>
        </label>
      </div>
      <BenchTable :rows="benchRows" :loading="benchLoading" />
    </div>
  </div>
</template>
