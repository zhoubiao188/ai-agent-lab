<script setup lang="ts">
import type { ReconcileView } from '../api'

defineProps<{ report: ReconcileView }>()
defineEmits<{ (e: 'heal'): void }>()

const types = [
  ['GHOST_ENTRY', '外部有、内部无'],
  ['LOST_ENTRY', '内部有、外部无'],
  ['DUPLICATE_ENTRY', '同键多笔'],
  ['AMOUNT_MISMATCH', '金额不符'],
  ['STATE_DRIFT', '账实不符'],
  ['ORPHAN_INTENT', '空意图']
]
</script>

<template>
  <div class="card">
    <h2>对账</h2>
    <div class="kv">
      <div><span>内部账面</span><strong>{{ report.internalTotal }}</strong></div>
      <div><span>外部实收</span><strong>{{ report.externalTotal }}</strong></div>
      <div><span>净差额</span><strong>{{ report.gap }}</strong></div>
      <div><span>可自愈 / 需人工</span><strong>{{ report.healable }} / {{ report.manual }}</strong></div>
    </div>

    <div class="row">
      <span class="tag" v-for="[k, label] in types" :key="k">
        {{ label }} {{ report.counts[k] || 0 }}
      </span>
      <button class="ghost" @click="$emit('heal')">跑一次自愈</button>
    </div>

    <table v-if="report.items.length" style="margin-top: 14px">
      <thead>
        <tr>
          <th>类型</th>
          <th>Saga / 步骤</th>
          <th>内部</th>
          <th>外部</th>
          <th>说明</th>
          <th>能不能自动修</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="(d, i) in report.items" :key="i">
          <td>{{ d.label }}</td>
          <td><code>{{ d.sagaId }}/{{ d.stepId }}</code></td>
          <td>{{ d.internal }}</td>
          <td>{{ d.external }}</td>
          <td class="muted">{{ d.detail }}</td>
          <td>
            <span class="tag" :class="d.autoHealable ? 'ok' : 'bad'">
              {{ d.autoHealable ? '可以' : '只能人工' }}
            </span>
          </td>
        </tr>
      </tbody>
    </table>
    <p v-else class="hint">账面对得上,没有差异。</p>
  </div>
</template>
