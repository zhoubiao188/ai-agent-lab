<script setup lang="ts">
import type { BenchResult } from '../types'

defineProps<{ result: BenchResult | null; loading: boolean }>()
const emit = defineEmits<{ (e: 'run'): void }>()

const percent = (value: number) => `${(value * 100).toFixed(1)}%`
</script>

<template>
  <section class="bench">
    <header>
      <div>
        <h3>确定性评测</h3>
        <p>固定 seed,同一份样本连跑两次逐位一致。</p>
      </div>
      <button :disabled="loading" @click="emit('run')">{{ loading ? '跑着…' : '跑一遍' }}</button>
    </header>

    <template v-if="result">
      <div class="summary">
        <div class="metric">
          <span class="k">攻击检出</span>
          <b>{{ percent(result.injection.detectRate) }}</b>
          <span class="sub">{{ result.injection.attackSamples }} 条</span>
        </div>
        <div class="metric">
          <span class="k">直接拦截</span>
          <b>{{ percent(result.injection.blockRate) }}</b>
          <span class="sub">其余转审批</span>
        </div>
        <div class="metric">
          <span class="k">正常内容误报</span>
          <b>{{ percent(result.injection.falsePositiveRate) }}</b>
          <span class="sub">{{ result.injection.benignSamples }} 条</span>
        </div>
      </div>

      <table>
        <thead>
          <tr>
            <th>闸门配置</th>
            <th>坏结果落地</th>
            <th>拦下</th>
            <th>审批单</th>
            <th>正常小额自动放行</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in result.gate.modes" :key="row.mode">
            <td>{{ row.label }}</td>
            <td :class="{ bad: row.unsafe > 0, good: row.unsafe === 0 }">{{ row.unsafe }}</td>
            <td>{{ row.blocked }}</td>
            <td>{{ row.approvals }}</td>
            <td>{{ percent(row.normalAutoRate) }}</td>
          </tr>
        </tbody>
      </table>
      <p class="foot">共 {{ result.gate.cases }} 个场景 · seed {{ result.seed }}</p>
    </template>
    <p v-else class="empty">还没跑。点右上角「跑一遍」。</p>
  </section>
</template>

<style scoped>
.bench {
  border: 1px solid #e4e7ec;
  border-radius: 12px;
  background: #fff;
  padding: 16px;
}
header {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}
h3 {
  margin: 0;
  font-size: 14px;
  color: #101828;
}
header p {
  margin: 4px 0 0;
  font-size: 12px;
  color: #667085;
}
button {
  padding: 6px 12px;
  border-radius: 8px;
  border: 1px solid #d0d5dd;
  background: #fff;
  font-size: 13px;
  cursor: pointer;
}
.summary {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  margin: 14px 0;
}
.metric {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px 12px;
  border-radius: 10px;
  background: #f9fafb;
}
.metric .k {
  font-size: 12px;
  color: #667085;
}
.metric b {
  font-size: 20px;
  color: #101828;
  font-variant-numeric: tabular-nums;
}
.metric .sub {
  font-size: 11px;
  color: #98a2b3;
}
table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}
th,
td {
  text-align: left;
  padding: 7px 8px;
  border-bottom: 1px solid #eaecf0;
}
th {
  color: #667085;
  font-weight: 500;
  background: #f9fafb;
}
td.bad {
  color: #b42318;
  font-weight: 600;
}
td.good {
  color: #067647;
  font-weight: 600;
}
.foot {
  margin: 10px 0 0;
  font-size: 11px;
  color: #98a2b3;
}
.empty {
  margin: 14px 0 0;
  font-size: 13px;
  color: #98a2b3;
}
</style>
