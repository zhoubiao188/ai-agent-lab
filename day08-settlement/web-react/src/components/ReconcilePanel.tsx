import type { ReconcileView } from '../api'

const TYPES: [string, string][] = [
  ['GHOST_ENTRY', '外部有、内部无'],
  ['LOST_ENTRY', '内部有、外部无'],
  ['DUPLICATE_ENTRY', '同键多笔'],
  ['AMOUNT_MISMATCH', '金额不符'],
  ['STATE_DRIFT', '账实不符'],
  ['ORPHAN_INTENT', '空意图']
]

export function ReconcilePanel(props: { report: ReconcileView; onHeal: () => void }) {
  const r = props.report
  return (
    <div className="card">
      <h2>对账</h2>
      <div className="kv">
        <div><span>内部账面</span><strong>{r.internalTotal}</strong></div>
        <div><span>外部实收</span><strong>{r.externalTotal}</strong></div>
        <div><span>净差额</span><strong>{r.gap}</strong></div>
        <div><span>可自愈 / 需人工</span><strong>{r.healable} / {r.manual}</strong></div>
      </div>

      <div className="row">
        {TYPES.map(([k, label]) => (
          <span className="tag" key={k}>{label} {r.counts[k] ?? 0}</span>
        ))}
        <button className="ghost" onClick={props.onHeal}>跑一次自愈</button>
      </div>

      {r.items.length > 0 ? (
        <table style={{ marginTop: 14 }}>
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
            {r.items.map((d, i) => (
              <tr key={i}>
                <td>{d.label}</td>
                <td><code>{d.sagaId}/{d.stepId}</code></td>
                <td>{d.internal}</td>
                <td>{d.external}</td>
                <td className="muted">{d.detail}</td>
                <td>
                  <span className={`tag ${d.autoHealable ? 'ok' : 'bad'}`}>
                    {d.autoHealable ? '可以' : '只能人工'}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : (
        <p className="hint">账面对得上,没有差异。</p>
      )}
    </div>
  )
}
