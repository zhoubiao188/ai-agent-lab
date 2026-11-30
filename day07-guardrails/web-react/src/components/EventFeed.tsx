import type { FeedEvent } from '../types'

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

const clock = (at: number) => new Date(at).toLocaleTimeString('zh-CN', { hour12: false })

export function EventFeed({ events }: { events: FeedEvent[] }) {
  return (
    <div className="feed">
      <div className="feed-head">
        <span>事件流</span>
        <span className="count">{events.length} 条</span>
      </div>
      <ol>
        {events.map((event) => (
          <li key={event.seq} data-tone={TONE[event.type] || 'info'}>
            <span className="time">{clock(event.at)}</span>
            <span className="type">{event.type}</span>
            <span className="text">{describe(event)}</span>
          </li>
        ))}
      </ol>
      {!events.length && <p className="empty">还没有事件。点上面的「发起一次退款」试试。</p>}
    </div>
  )
}
