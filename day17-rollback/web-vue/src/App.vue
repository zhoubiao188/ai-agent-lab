<script setup lang="ts">
import { ref, watch } from 'vue'
import { preview, replay, resultText, type Report, type Replay } from '../../shared/api'

const minute = ref(18)
const first = ref('ROLLBACK')
const report = ref<Report>()
const outcome = ref<Replay>()
const previewError = ref(false)
const replayError = ref(false)

watch(minute, async (value, _, cleanup) => {
  const { signal, abort } = controller()
  cleanup(abort)
  previewError.value = false
  report.value = undefined
  try {
    const data = await preview(value, signal)
    if (!signal.aborted) report.value = data
  } catch {
    if (!signal.aborted) previewError.value = true
  }
}, { immediate: true })

watch(first, async (value, _, cleanup) => {
  const { signal, abort } = controller()
  cleanup(abort)
  replayError.value = false
  outcome.value = undefined
  try {
    const data = await replay(value, signal)
    if (!signal.aborted) outcome.value = data
  } catch {
    if (!signal.aborted) replayError.value = true
  }
}, { immediate: true })

function controller() {
  const request = new AbortController()
  return { signal: request.signal, abort: () => request.abort() }
}
</script>

<template>
  <main>
    <h1>退款 Agent · 回滚演练</h1>
    <section>
      <label>发布后第 {{ minute }} 分钟
        <input type="range" min="0" max="120" v-model.number="minute" />
      </label>
      <small>第 20 分钟封口 · 第 45 分钟关闭 · 第 90 分钟清理墓碑</small>
      <p v-if="previewError" role="alert">预览失败，请检查网关和服务后重试。</p>
      <template v-if="report">
        <p><strong>{{ report.stage }} · {{ report.eligible }} / {{ report.rows.length }} 个候选</strong>（含需重新开放的会话）</p>
        <div class="table">
          <table>
            <thead><tr><th>会话</th><th>预计完成 / 截止（分）</th><th>决策</th><th>处理依据</th></tr></thead>
            <tbody>
              <tr v-for="row in report.rows" :key="row.id">
                <td>{{ row.id }} · {{ row.description }}</td>
                <td>{{ row.finishAt }} / {{ row.deadline }}</td>
                <td><code :class="row.action">{{ row.action }}</code></td>
                <td>{{ row.reason }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </template>
    </section>
    <section>
      <h2>并发回放 · 固定第 10 分钟，会话 A</h2>
      <label>先抢到 epoch 7 的操作
        <select v-model="first">
          <option value="ROLLBACK">回切</option>
          <option value="DISPATCH">派单</option>
        </select>
      </label>
      <output v-if="outcome">{{ resultText(outcome) }}</output>
      <p v-if="replayError" role="alert">回放失败，请检查连接。</p>
    </section>
  </main>
</template>
