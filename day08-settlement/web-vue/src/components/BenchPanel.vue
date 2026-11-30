<script setup lang="ts">
import type { BenchView } from '../api'

defineProps<{ bench: BenchView | null; busy: boolean }>()
defineEmits<{ (e: 'run'): void }>()
</script>

<template>
  <div class="card">
    <h2>评测:200 笔订单 × 5 种配置</h2>
    <div class="row">
      <button :disabled="busy" @click="$emit('run')">{{ busy ? '跑着…' : '跑评测' }}</button>
      <span class="muted">同样的 seed,同样的故障序列,只换恢复策略</span>
    </div>

    <table v-if="bench" style="margin-top: 14px">
      <thead>
        <tr>
          <th>配置</th>
          <th>走完全程</th>
          <th>对账差异</th>
          <th>净差额</th>
          <th>钱货说反</th>
          <th>卡在中间态</th>
          <th>需人工</th>
          <th>调用次数</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="r in bench.results" :key="r.configId">
          <td><strong>{{ r.configId }}</strong> <span class="muted">{{ r.label }}</span></td>
          <td>{{ r.completed }}</td>
          <td>{{ r.fundDiff }}</td>
          <td>{{ r.netGap }}</td>
          <td>{{ r.moneyWrong }}</td>
          <td>{{ r.stuck }}</td>
          <td>{{ r.manual }}</td>
          <td>{{ r.calls }}</td>
        </tr>
      </tbody>
    </table>
    <p v-else class="hint">点一下"跑评测",五套配置各跑 200 笔,大约一秒。</p>
  </div>
</template>
