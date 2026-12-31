<script setup lang="ts">
import { ref, watch } from 'vue'
import { actions, choices, events, initial, replay, type Step } from '../../shared/api'

const sequence = ref(initial)
const rows = ref<Step[]>([])
const status = ref('')

watch(sequence, async (value, _, onCleanup) => {
  const request = new AbortController()
  onCleanup(() => request.abort())
  status.value = '对账中…'
  try {
    const result = await replay(value, request.signal)
    if (!request.signal.aborted) {
      rows.value = result
      status.value = ''
    }
  } catch {
    if (!request.signal.aborted) status.value = '回放失败，请检查网关和服务后重置'
  }
}, { immediate: true })
</script>

<template>
  <main>
    <header><span>退款单 R-731</span><strong>¥299.00</strong></header>
    <h1>退款 Agent 乱序对账</h1>
    <p>点击事件追加一条模拟回执，观察两种写入策略的结果。</p>
    <section>
      <button v-for="key in choices" :key="key" :disabled="sequence.length >= 32"
              @click="sequence = [...sequence, key]">{{ events[key] }}</button>
    </section>
    <nav>
      <strong>到达顺序 · {{ sequence.length }} / 32</strong>
      <button @click="sequence = [...sequence].reverse()">反转顺序</button>
      <button @click="sequence = [...initial]">重置</button>
    </nav>
    <p v-if="status" role="status">{{ status }}</p>
    <div v-else class="table">
      <table>
        <thead><tr><th>事件</th><th>末次覆盖</th><th>合并结果</th><th>Agent 动作</th></tr></thead>
        <tbody>
          <tr v-for="(row, index) in rows" :key="index">
            <td>{{ index + 1 }}　{{ events[row.event] }}</td>
            <td :class="{ diff: row.lastWrite !== row.merged }">{{ row.lastWrite }}</td>
            <td :class="row.merged">{{ row.merged }}</td>
            <td>{{ actions[row.action] }}</td>
          </tr>
        </tbody>
      </table>
    </div>
  </main>
</template>
