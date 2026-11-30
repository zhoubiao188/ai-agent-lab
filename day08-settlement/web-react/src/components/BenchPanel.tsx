import type { BenchView } from '../api'

export function BenchPanel(props: { bench: BenchView | null; busy: boolean; onRun: () => void }) {
  return (
    <div className="card">
      <h2>评测:200 笔订单 × 5 种配置</h2>
      <div className="row">
        <button disabled={props.busy} onClick={props.onRun}>
          {props.busy ? '跑着…' : '跑评测'}
        </button>
        <span className="muted">同样的 seed,同样的故障序列,只换恢复策略</span>
      </div>

      {props.bench ? (
        <table style={{ marginTop: 14 }}>
          <thead>
            <tr>
              <th>配置</th>
              <th>走完全程</th>
              <th>对账差异</th>
              <th>净差额</th>
              <th>钱货说反</th>
              <th>卡在中间态</th>
              <th>需人工</th>
              <th>调用次数</th>
            </tr>
          </thead>
          <tbody>
            {props.bench.results.map((r) => (
              <tr key={r.configId}>
                <td><strong>{r.configId}</strong> <span className="muted">{r.label}</span></td>
                <td>{r.completed}</td>
                <td>{r.fundDiff}</td>
                <td>{r.netGap}</td>
                <td>{r.moneyWrong}</td>
                <td>{r.stuck}</td>
                <td>{r.manual}</td>
                <td>{r.calls}</td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : (
        <p className="hint">点一下"跑评测",五套配置各跑 200 笔,大约一秒。</p>
      )}
    </div>
  )
}
