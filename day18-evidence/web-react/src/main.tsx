import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { actions, choices, events, initial, replay, type Step } from '../../shared/api'
import '../../shared/style.css'

function App() {
  const [sequence, setSequence] = useState(initial)
  const [rows, setRows] = useState<Step[]>([])
  const [status, setStatus] = useState('对账中…')

  useEffect(() => {
    const request = new AbortController()
    setStatus('对账中…')
    replay(sequence, request.signal).then(result => {
      if (!request.signal.aborted) {
        setRows(result)
        setStatus('')
      }
    }).catch(() => {
      if (!request.signal.aborted) setStatus('回放失败，请检查网关和服务后重置')
    })
    return () => request.abort()
  }, [sequence])

  return (
    <main>
      <header><span>退款单 R-731</span><strong>¥299.00</strong></header>
      <h1>退款 Agent 乱序对账</h1>
      <p>点击事件追加一条模拟回执，观察两种写入策略的结果。</p>
      <section>
        {choices.map(key => (
          <button key={key} disabled={sequence.length >= 32}
                  onClick={() => setSequence(list => [...list, key])}>{events[key]}</button>
        ))}
      </section>
      <nav>
        <strong>到达顺序 · {sequence.length} / 32</strong>
        <button onClick={() => setSequence(list => [...list].reverse())}>反转顺序</button>
        <button onClick={() => setSequence([...initial])}>重置</button>
      </nav>
      {status ? <p role="status">{status}</p> : (
        <div className="table">
          <table>
            <thead><tr><th>事件</th><th>末次覆盖</th><th>合并结果</th><th>Agent 动作</th></tr></thead>
            <tbody>
              {rows.map((row, index) => (
                <tr key={index}>
                  <td>{index + 1}　{events[row.event]}</td>
                  <td className={row.lastWrite !== row.merged ? 'diff' : ''}>{row.lastWrite}</td>
                  <td className={row.merged}>{row.merged}</td>
                  <td>{actions[row.action]}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </main>
  )
}

createRoot(document.getElementById('app')!).render(<App />)
