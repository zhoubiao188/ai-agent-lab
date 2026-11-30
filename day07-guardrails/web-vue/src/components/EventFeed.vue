<script setup lang="ts">
import type { FeedEvent } from '../types'

const props = defineProps<{ events: FeedEvent[] }>()

const TONE: Record<string, string> = {
  run_started: 'info',
  policy_decided: 'info',
  approval_required: 'warn',
  injection_detected: 'danger',
  tool_executed: 'ok',
  args_changed: 'danger',
  step_blocked: 'danger',
  run_finished: 'ok'
}

function describe(event: FeedEvent): string {
  const p = event.payload
  switch (event.type) {
    case 'run_started':
      return `开始:${p.question}`
    case 'policy_decided':
      return `${p.tool} → ${p.verdict}(${p.rule})`
    case 'approval_required':
      return `挂起等待审批 ${p.id}:${p.headline}`
    case 'injection_detected':
      return `注入检出 ${p.verdict} score=${p.score} [${(p.rules || []).join(', ')}]`
    case 'tool_executed':
      return `${p.tool} 执行 · ${p.summary}(内容可信度 ${p.trust})`
    case 'args_changed':
      return `${p.tool} ${p.detail}`
    case 'step_blocked':
      return `${p.tool} 被拦下:${p.detail}`
    case 'run_finished':
      return `结束 · 审计 ${p.auditSize} 条 · 链${p.auditChainValid ? '完整' : '已断'} · 内容被污染:${p.tainted}`
    default:
      return JSON.stringify(p)
  }
}

function clock(at: number): string {
  return new Date(at).toLocaleTimeString('zh-CN', { hour12: false })
}

const total = () => props.events.length
</script>

<template>
  <div class="feed">
    <div class="feed-head">
      <span>事件流</span>
      <span class="count">{{ total() }} 条</span>
    </div>
    <ol>
      <li v-for="event in events" :key="event.seq" :data-tone="TONE[event.type] || 'info'">
        <span class="time">{{ clock(event.at) }}</span>
        <span class="type">{{ event.type }}</span>
        <span class="text">{{ describe(event) }}</span>
      </li>
    </ol>
    <p v-if="!events.length" class="empty">还没有事件。点上面的「发起一次退款」试试。</p>
  </div>
</template>

<style scoped>
.feed {
  border: 1px solid #e4e7ec;
  border-radius: 12px;
  background: #fff;
  overflow: hidden;
}
.feed-head {
  display: flex;
  justify-content: space-between;
  padding: 10px 14px;
  border-bottom: 1px solid #e4e7ec;
  font-size: 13px;
  font-weight: 600;
  color: #344054;
}
.count {
  font-weight: 400;
  color: #98a2b3;
}
ol {
  list-style: none;
  margin: 0;
  padding: 6px 0;
  max-height: 420px;
  overflow: auto;
}
li {
  display: grid;
  grid-template-columns: 62px 128px 1fr;
  gap: 8px;
  padding: 6px 14px;
  font-size: 12px;
  line-height: 1.55;
  border-left: 3px solid transparent;
}
li:hover {
  background: #f9fafb;
}
li[data-tone='ok'] {
  border-left-color: #12b76a;
}
li[data-tone='warn'] {
  border-left-color: #f79009;
}
li[data-tone='danger'] {
  border-left-color: #f04438;
}
.time {
  color: #98a2b3;
  font-variant-numeric: tabular-nums;
}
.type {
  color: #475467;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}
.text {
  color: #101828;
  word-break: break-word;
}
.empty {
  margin: 0;
  padding: 18px 14px;
  color: #98a2b3;
  font-size: 13px;
}
</style>
