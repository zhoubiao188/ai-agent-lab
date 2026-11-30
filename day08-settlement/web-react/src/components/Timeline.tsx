import type { StepView } from '../api'

const STATUS_TEXT: Record<string, string> = {
  SUCCEEDED: '成功',
  FAILED: '明确失败',
  UNCERTAIN: '不确定',
  SKIPPED: '跳过'
}

const tagClass = (s: string) => (s === 'SUCCEEDED' ? 'ok' : s === 'UNCERTAIN' ? 'warn' : 'bad')

export function Timeline(props: {
  forward: StepView[]
  compensations: StepView[]
  manual: string[]
}) {
  return (
    <>
      <div className="timeline">
        {props.forward.map((s, i) => (
          <div key={s.stepId} className={`step ${s.status}`}>
            <div className="no">{i + 1}</div>
            <div>
              <div className="tool">{s.stepId} · {s.tool}</div>
              <div className="msg">
                尝试 {s.attempts} 次 · {s.elapsedMillis}ms{s.message ? ` · ${s.message}` : ''}
              </div>
            </div>
            <span className={`tag ${tagClass(s.status)}`}>{STATUS_TEXT[s.status]}</span>
          </div>
        ))}
      </div>

      {props.compensations.length > 0 && (
        <>
          <div className="hint">补偿(逆序)</div>
          <div className="timeline">
            {props.compensations.map((c) => (
              <div key={c.stepId} className={`step ${c.status}`}>
                <div className="no">↩</div>
                <div>
                  <div className="tool">{c.tool} ← {c.stepId}</div>
                  <div className="msg">{c.message || '撤销完成'}</div>
                </div>
                <span className={`tag ${tagClass(c.status)}`}>{STATUS_TEXT[c.status]}</span>
              </div>
            ))}
          </div>
        </>
      )}

      {props.manual.length > 0 && (
        <>
          <div className="hint">人工待办(这些没法自动修)</div>
          <div className="log">
            {props.manual.map((m, i) => (
              <div key={i}>{m}</div>
            ))}
          </div>
        </>
      )}
    </>
  )
}
