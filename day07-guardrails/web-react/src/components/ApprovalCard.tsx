import type { ApprovalView } from '../types'

interface Props {
  approval: ApprovalView
  approver: string
  busy: boolean
  error: string
  onApprover: (value: string) => void
  onDecide: (approve: boolean) => void
}

export function ApprovalCard({ approval, approver, busy, error, onApprover, onDecide }: Props) {
  return (
    <article className="card">
      <header className="card-head">
        <div>
          <div className="eyebrow">
            <span className="risk" data-risk={approval.risk}>
              {approval.risk}
            </span>
            <span className="mono">{approval.id}</span>
            <span className="muted">{approval.tool}</span>
          </div>
          <h3>{approval.headline}</h3>
        </div>
        <span className="pill" data-status={approval.status}>
          {approval.status}
        </span>
      </header>

      <ul className="lines">
        {approval.lines.map((line) => (
          <li key={line.label} className={line.highlight ? 'hot' : ''}>
            <span className="label">{line.label}</span>
            <span className="value">{line.value}</span>
          </li>
        ))}
      </ul>

      <p className="reason">{approval.reason}</p>
      <p className="meta">
        发起人 <b>{approval.requestedBy}</b> · 参数指纹 <code>{approval.argsHash}</code>
      </p>

      {approval.status === 'PENDING' && (
        <div className="actions">
          <input
            value={approver}
            placeholder="审批人(不能是发起人)"
            onChange={(event) => onApprover(event.target.value)}
          />
          <button className="ok" disabled={busy} onClick={() => onDecide(true)}>
            通过
          </button>
          <button className="danger" disabled={busy} onClick={() => onDecide(false)}>
            拒绝
          </button>
        </div>
      )}
      {error && <p className="error">{error}</p>}
      {approval.decidedBy && (
        <p className="meta">
          已由 {approval.decidedBy} 处理:{approval.note}
        </p>
      )}
    </article>
  )
}
