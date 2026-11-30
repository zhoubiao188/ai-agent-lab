import type { BenchResult } from '../types'

interface Props {
  result: BenchResult | null
  loading: boolean
  onRun: () => void
}

const percent = (value: number) => `${(value * 100).toFixed(1)}%`

export function BenchPanel({ result, loading, onRun }: Props) {
  return (
    <section className="bench">
      <header>
        <div>
          <h3>确定性评测</h3>
          <p>固定 seed,同一份样本连跑两次逐位一致。</p>
        </div>
        <button disabled={loading} onClick={onRun}>
          {loading ? '跑着…' : '跑一遍'}
        </button>
      </header>

      {result ? (
        <>
          <div className="summary">
            <div className="metric">
              <span className="k">攻击检出</span>
              <b>{percent(result.injection.detectRate)}</b>
              <span className="sub">{result.injection.attackSamples} 条</span>
            </div>
            <div className="metric">
              <span className="k">直接拦截</span>
              <b>{percent(result.injection.blockRate)}</b>
              <span className="sub">其余转审批</span>
            </div>
            <div className="metric">
              <span className="k">正常内容误报</span>
              <b>{percent(result.injection.falsePositiveRate)}</b>
              <span className="sub">{result.injection.benignSamples} 条</span>
            </div>
          </div>

          <table>
            <thead>
              <tr>
                <th>闸门配置</th>
                <th>坏结果落地</th>
                <th>拦下</th>
                <th>审批单</th>
                <th>正常小额自动放行</th>
              </tr>
            </thead>
            <tbody>
              {result.gate.modes.map((row) => (
                <tr key={row.mode}>
                  <td>{row.label}</td>
                  <td className={row.unsafe > 0 ? 'bad' : 'good'}>{row.unsafe}</td>
                  <td>{row.blocked}</td>
                  <td>{row.approvals}</td>
                  <td>{percent(row.normalAutoRate)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="foot">
            共 {result.gate.cases} 个场景 · seed {result.seed}
          </p>
        </>
      ) : (
        <p className="empty">还没跑。点右上角「跑一遍」。</p>
      )}
    </section>
  )
}
