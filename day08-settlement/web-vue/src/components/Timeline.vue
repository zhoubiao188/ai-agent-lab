<script setup lang="ts">
import type { StepView } from '../api'

defineProps<{
  forward: StepView[]
  compensations: StepView[]
  manual: string[]
}>()

const statusText: Record<string, string> = {
  SUCCEEDED: '成功',
  FAILED: '明确失败',
  UNCERTAIN: '不确定',
  SKIPPED: '跳过'
}

const tagClass = (s: string) => (s === 'SUCCEEDED' ? 'ok' : s === 'UNCERTAIN' ? 'warn' : 'bad')
</script>

<template>
  <div class="timeline">
    <div v-for="(s, i) in forward" :key="s.stepId" class="step" :class="s.status">
      <div class="no">{{ i + 1 }}</div>
      <div>
        <div class="tool">{{ s.stepId }} · {{ s.tool }}</div>
        <div class="msg">
          尝试 {{ s.attempts }} 次 · {{ s.elapsedMillis }}ms
          <template v-if="s.message"> · {{ s.message }}</template>
        </div>
      </div>
      <span class="tag" :class="tagClass(s.status)">{{ statusText[s.status] }}</span>
    </div>
  </div>

  <template v-if="compensations.length">
    <div class="hint">补偿(逆序)</div>
    <div class="timeline">
      <div v-for="c in compensations" :key="c.stepId" class="step" :class="c.status">
        <div class="no">↩</div>
        <div>
          <div class="tool">{{ c.tool }} ← {{ c.stepId }}</div>
          <div class="msg">{{ c.message || '撤销完成' }}</div>
        </div>
        <span class="tag" :class="tagClass(c.status)">{{ statusText[c.status] }}</span>
      </div>
    </div>
  </template>

  <template v-if="manual.length">
    <div class="hint">人工待办(这些没法自动修)</div>
    <div class="log">
      <div v-for="(m, i) in manual" :key="i">{{ m }}</div>
    </div>
  </template>
</template>
