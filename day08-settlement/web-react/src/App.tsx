import { useEffect, useState } from 'react'
import { post, type BenchView, type ReconcileView, type RunView } from './api'
import { Timeline } from './components/Timeline'
import { ReconcilePanel } from './components/ReconcilePanel'
import { BenchPanel } from './components/BenchPanel'

const CONFIGS = [
  { id: 'C0', label: 'C0 裸执行(无意图/无重试/无补偿)' },
  { id: 'C1', label: 'C1 +重试' },
  { id: 'C2', label: 'C2 +写前意图 +对账自愈' },
  { id: 'C3', label: 'C3 +逆序补偿(超时当失败)' },
  { id: 'C4', label: 'C4 超时挂起 + 补偿 + 对账' }
]

const STEPS = [
  { id: 'S1', label: 'S1 createOrder' },
  { id: 'S2', label: 'S2 reserveStock' },
  { id: 'S3', label: 'S3 charge(动钱)' },
  { id: 'S4', label: 'S4 markPaid' },
  { id: 'S5', label: 'S5 ship(不可逆)' },
  { id: 'S6', label: 'S6 notify(不可逆)' }
]

const MODES = [
  { id: 'FAIL_BEFORE', label: '明确失败,没发生' },
  { id: 'FAIL_AFTER', label: '返回 502,但其实做了' },
  { id: 'TIMEOUT_AFTER', label: '超时,但其实做了' },
  { id: 'TIMEOUT_BEFORE', label: '超时,而且没做' }
]

const STATE_TEXT: Record<string, string> = {
  COMMITTED: '全部成功',
  COMPENSATED: '已回滚,等于没发生',
  NEEDS_RECONCILE: '不确定,等对账',
  MANUAL_REQUIRED: '撞上不可逆边界,转人工'
}

export default function App() {
  const [config, setConfig] = useState('C4')
  const [faultStep, setFaultStep] = useState('S3')
  const [faultMode, setFaultMode] = useState('TIMEOUT_AFTER')
  const [amount, setAmount] = useState('299.00')

  const [run, setRun] = useState<RunView | null>(null)
  const [reconcile, setReconcile] = useState<ReconcileView | null>(null)
  const [bench, setBench] = useState<BenchView | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    setError('')
  }, [])

  async function execute() {
    setBusy(true)
    setError('')
    try {
      const r = await post<RunView>('/api/run', { config, faultStep, faultMode, amount })
      setRun(r)
      setReconcile(await post<ReconcileView>('/api/reconcile'))
    } catch (e) {
      setError(String(e))
    } finally {
      setBusy(false)
    }
  }

  async function reset() {
    await post('/api/reset')
    setRun(null)
    setReconcile(null)
  }

  async function heal() {
    await post('/api/heal')
    setReconcile(await post<ReconcileView>('/api/reconcile'))
  }

  async function runBench() {
    setBusy(true)
    setError('')
    try {
      setBench(await post<BenchView>('/api/bench?sagas=200'))
    } catch (e) {
      setError(String(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="wrap">
      <header>
        <h1>Saga 补偿与对账 · 钱出去了,订单没改</h1>
        <p>六个步骤、四种故障、五种恢复配置。每一步都可能"做了但没告诉你",看这套东西怎么把账拉回来。</p>
      </header>

      <div className="card">
        <h2>注入一次故障</h2>
        <div className="grid">
          <label className="field">
            恢复配置
            <select value={config} onChange={(e) => setConfig(e.target.value)}>
              {CONFIGS.map((c) => (
                <option key={c.id} value={c.id}>{c.label}</option>
              ))}
            </select>
          </label>
          <label className="field">
            在第几步出事
            <select value={faultStep} onChange={(e) => setFaultStep(e.target.value)}>
              {STEPS.map((s) => (
                <option key={s.id} value={s.id}>{s.label}</option>
              ))}
            </select>
          </label>
          <label className="field">
            怎么出事
            <select value={faultMode} onChange={(e) => setFaultMode(e.target.value)}>
              {MODES.map((m) => (
                <option key={m.id} value={m.id}>{m.label}</option>
              ))}
            </select>
          </label>
          <label className="field">
            订单金额
            <input value={amount} onChange={(e) => setAmount(e.target.value)} />
          </label>
        </div>
        <div className="row">
          <button disabled={busy} onClick={execute}>{busy ? '执行中…' : '执行一次'}</button>
          <button className="ghost" onClick={reset}>重置世界</button>
          <span className="muted">每次执行生成一笔新订单,故障只作用在这一笔上</span>
        </div>
        {error && <div className="err">{error}</div>}
      </div>

      {run && (
        <div className="card">
          <h2>
            本次结果
            <span className={`tag ${run.state === 'COMMITTED' || run.state === 'COMPENSATED' ? 'ok' : run.state === 'NEEDS_RECONCILE' ? 'warn' : 'bad'}`}>
              {STATE_TEXT[run.state] ?? run.state}
            </span>
            <span className="tag">{run.sagaId}</span>
          </h2>
          <div className="kv">
            <div><span>订单状态</span><strong>{run.orderStatus}</strong></div>
            <div><span>资金净额</span><strong>{run.netAmount}</strong></div>
            <div><span>工具调用</span><strong>{run.calls}</strong></div>
            <div><span>结论</span><strong style={{ fontSize: 13 }}>{run.reason}</strong></div>
          </div>
          <Timeline forward={run.forward} compensations={run.compensations} manual={run.manual} />
          <div className="hint">日志(只追加,不修改)</div>
          <div className="log">
            {run.events.map((e) => (
              <div key={e.seq}>
                #{e.seq} {e.type} <span className="muted">{e.stepId} {e.tool}</span> {e.note}
              </div>
            ))}
          </div>
        </div>
      )}

      {reconcile && <ReconcilePanel report={reconcile} onHeal={heal} />}

      <BenchPanel bench={bench} busy={busy} onRun={runBench} />
    </div>
  )
}
