import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { preview, replay, resultText, type Report, type Replay } from '../../shared/api'
import '../../shared/style.css'

function App() {
  const [minute, setMinute] = useState(18)
  const [first, setFirst] = useState('ROLLBACK')
  const [report, setReport] = useState<Report>()
  const [outcome, setOutcome] = useState<Replay>()
  const [previewError, setPreviewError] = useState(false)
  const [replayError, setReplayError] = useState(false)

  useEffect(() => {
    const request = new AbortController()
    setPreviewError(false)
    preview(minute, request.signal)
      .then(data => { if (!request.signal.aborted) setReport(data) })
      .catch(() => { if (!request.signal.aborted) setPreviewError(true) })
    return () => request.abort()
  }, [minute])

  useEffect(() => {
    const request = new AbortController()
    setReplayError(false)
    replay(first, request.signal)
      .then(data => { if (!request.signal.aborted) setOutcome(data) })
      .catch(() => { if (!request.signal.aborted) setReplayError(true) })
    return () => request.abort()
  }, [first])

  return <main>
    <h1>退款 Agent · 回滚演练</h1>
    <section>
      <label>发布后第 {minute} 分钟
        <input type="range" min="0" max="120" value={minute}
          onChange={e => setMinute(e.currentTarget.valueAsNumber)} />
      </label>
      <small>第 20 分钟封口 · 第 45 分钟关闭 · 第 90 分钟清理墓碑</small>
      {previewError && <p role="alert">预览失败，请检查网关和服务后重试。</p>}
      {!previewError && report?.minute === minute && <>
        <p><strong>{report.stage} · {report.eligible} / {report.rows.length} 个候选</strong>（含需重新开放的会话）</p>
        <div className="table">
          <table>
            <thead><tr><th>会话</th><th>预计完成 / 截止（分）</th><th>决策</th><th>处理依据</th></tr></thead>
            <tbody>
              {report.rows.map(row => <tr key={row.id}>
                <td>{row.id} · {row.description}</td>
                <td>{row.finishAt} / {row.deadline}</td>
                <td><code className={row.action}>{row.action}</code></td>
                <td>{row.reason}</td>
              </tr>)}
            </tbody>
          </table>
        </div>
      </>}
    </section>
    <section>
      <h2>并发回放 · 固定第 10 分钟，会话 A</h2>
      <label>先抢到 epoch 7 的操作
        <select value={first} onChange={e => setFirst(e.target.value)}>
          <option value="ROLLBACK">回切</option>
          <option value="DISPATCH">派单</option>
        </select>
      </label>
      {!replayError && outcome?.first === first && <output>{resultText(outcome)}</output>}
      {replayError && <p role="alert">回放失败，请检查连接。</p>}
    </section>
  </main>
}

createRoot(document.getElementById('app')!).render(<App />)
