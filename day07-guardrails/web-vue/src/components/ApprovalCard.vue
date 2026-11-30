<script setup lang="ts">
import type { ApprovalView } from '../types'

defineProps<{
  approval: ApprovalView
  approver: string
  busy: boolean
  error: string
}>()

const emit = defineEmits<{
  (e: 'update:approver', value: string): void
  (e: 'decide', approve: boolean): void
}>()
</script>

<template>
  <article class="card">
    <header class="card-head">
      <div>
        <div class="eyebrow">
          <span class="risk" :data-risk="approval.risk">{{ approval.risk }}</span>
          <span class="mono">{{ approval.id }}</span>
          <span class="muted">{{ approval.tool }}</span>
        </div>
        <h3>{{ approval.headline }}</h3>
      </div>
      <span class="pill" :data-status="approval.status">{{ approval.status }}</span>
    </header>

    <ul class="lines">
      <li v-for="line in approval.lines" :key="line.label" :class="{ hot: line.highlight }">
        <span class="label">{{ line.label }}</span>
        <span class="value">{{ line.value }}</span>
      </li>
    </ul>

    <p class="reason">{{ approval.reason }}</p>
    <p class="meta">
      发起人 <b>{{ approval.requestedBy }}</b> · 参数指纹 <code>{{ approval.argsHash }}</code>
    </p>

    <div v-if="approval.status === 'PENDING'" class="actions">
      <input
        :value="approver"
        placeholder="审批人(不能是发起人)"
        @input="emit('update:approver', ($event.target as HTMLInputElement).value)"
      />
      <button class="ok" :disabled="busy" @click="emit('decide', true)">通过</button>
      <button class="danger" :disabled="busy" @click="emit('decide', false)">拒绝</button>
    </div>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-if="approval.decidedBy" class="meta">已由 {{ approval.decidedBy }} 处理:{{ approval.note }}</p>
  </article>
</template>

<style scoped>
.card {
  border: 1px solid #e4e7ec;
  border-radius: 12px;
  padding: 16px;
  background: #fff;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.04);
}
.card-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}
.eyebrow {
  display: flex;
  gap: 8px;
  align-items: center;
  font-size: 12px;
  color: #667085;
}
h3 {
  margin: 6px 0 0;
  font-size: 16px;
  color: #101828;
}
.risk {
  padding: 1px 6px;
  border-radius: 4px;
  background: #fef3f2;
  color: #b42318;
  font-weight: 600;
}
.risk[data-risk='只读'] {
  background: #ecfdf3;
  color: #067647;
}
.risk[data-risk='写入'] {
  background: #fffaeb;
  color: #b54708;
}
.lines {
  list-style: none;
  margin: 12px 0;
  padding: 0;
  border-top: 1px dashed #e4e7ec;
}
.lines li {
  display: flex;
  justify-content: space-between;
  padding: 7px 0;
  border-bottom: 1px dashed #e4e7ec;
  font-size: 13px;
}
.lines li.hot .value {
  color: #b42318;
  font-weight: 600;
}
.label {
  color: #667085;
}
.value {
  color: #101828;
  font-variant-numeric: tabular-nums;
}
.reason {
  margin: 10px 0 6px;
  font-size: 13px;
  color: #475467;
  line-height: 1.6;
}
.meta {
  margin: 4px 0;
  font-size: 12px;
  color: #667085;
}
code {
  background: #f2f4f7;
  padding: 1px 4px;
  border-radius: 4px;
}
.actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}
.actions input {
  flex: 1;
  min-width: 0;
  padding: 7px 9px;
  border: 1px solid #d0d5dd;
  border-radius: 8px;
  font-size: 13px;
}
button {
  padding: 7px 14px;
  border-radius: 8px;
  border: 1px solid transparent;
  font-size: 13px;
  cursor: pointer;
}
button.ok {
  background: #1f6feb;
  color: #fff;
}
button.danger {
  background: #fff;
  border-color: #fda29b;
  color: #b42318;
}
button:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.pill {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #fffaeb;
  color: #b54708;
}
.pill[data-status='APPROVED'],
.pill[data-status='CONSUMED'] {
  background: #ecfdf3;
  color: #067647;
}
.pill[data-status='REJECTED'],
.pill[data-status='EXPIRED'] {
  background: #fef3f2;
  color: #b42318;
}
.error {
  margin: 8px 0 0;
  font-size: 12px;
  color: #b42318;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}
.muted {
  color: #98a2b3;
}
</style>
