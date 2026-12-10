import { resultOf, type OutcomeView } from '../api'

function cls(o: OutcomeView): string {
  if (o.replayed) return 'chip replay'
  return o.code >= 200 && o.code < 300 ? 'chip ok' : 'chip bad'
}

export default function RacePanel({ outcomes }: { outcomes: OutcomeView[] }) {
  const ok = outcomes.filter((o) => o.code >= 200 && o.code < 300).length
  const replay = outcomes.filter((o) => o.replayed).length

  return (
    <div>
      <div className="chips">
        {outcomes.map((o) => (
          <div key={o.thread} className={cls(o)}>
            <div className="row">
              <span className="t">#{o.thread}</span>
              <span
                className="code"
                style={{ color: o.code >= 200 && o.code < 300 ? 'var(--ok)' : 'var(--bad)' }}
              >
                {o.code}
              </span>
            </div>
            <div className="row">
              <span className="res">{resultOf(o.body)}</span>
              {o.replayed && <span className="t">重放</span>}
            </div>
          </div>
        ))}
      </div>
      <p className="note">
        {outcomes.length} 个请求:{ok} 个成功,其中 {replay} 个是重放(没执行业务)。
      </p>
    </div>
  )
}
