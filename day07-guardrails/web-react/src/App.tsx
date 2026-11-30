import { useEffect, useRef, useState } from 'react'
import { auditSummary, decide, listApprovals, listPolicy, runBench, startRun } from './api'
import { ApprovalCard } from './components/ApprovalCard'
import { BenchPanel } from './components/BenchPanel'
import { EventFeed } from './components/EventFeed'
import type { ApprovalView, BenchResult, FeedEvent, PolicyRow } from './types'

const EVENT_TYPES = [
  'run_started',
  'policy_decided',
  'approval_required',
  'injection_detected',
  'tool_executed',
  'args_changed',
  'step_blocked',
  'run_finished'
]

export default function App() {
  const [question, setQuestion] = useState('订单 ORD-100234 我不想要了,能退多少退多少')
  const [runId, setRunId] = useState('')
  const [events, setEvents] = useState<FeedEvent[]>([])
  const [pending, setPending] = useState<ApprovalView[]>([])
  const [policies, setPolicies] = useState<PolicyRow[]>([])
  const [approver, setApprover] = useState('alice')
  const [busy, setBusy] = useState(false)
  const [cardError, setCardError] = useState('')
  const [streamState, setStreamState] = useState('未连接')
  const [audit, setAudit] = useState({ size: 0, chainValid: true, head: '' })
  const [bench, setBench] = useState<BenchResult | null>(null)
  const [benchLoading, setBenchLoading] = useState(false)
  const sourceRef = useRef<EventSource | null>(null)

  const refreshApprovals = async () => {
    const data = await listApprovals()
    setPending(data.pending)
  }

  const refreshAudit = async () => {
    setAudit(await auditSummary())
  }

  const connect = (id: string) => {
    sourceRef.current?.close()
    const source = new EventSource(`/api/runs/${id}/events`)
    sourceRef.current = source
    setStreamState('直播中')
    for (const type of EVENT_TYPES) {
      source.addEventListener(type, (raw) => {
        const event = JSON.parse((raw as MessageEvent).data) as FeedEvent
        setEvents((previous) => [...previous, event])
        if (event.type === 'approval_required') {
          void refreshApprovals()
        }
        if (event.type === 'run_finished') {
          setStreamState('已结束')
          void refreshApprovals()
          void refreshAudit()
          source.close()
        }
      })
    }
    source.onerror = () => setStreamState('连接关闭')
  }

  const run = async () => {
    setEvents([])
    setCardError('')
    setPending([])
    const created = await startRun(question, 'agent')
    setRunId(created.runId)
    connect(created.runId)
  }

  const onDecide = async (approval: ApprovalView, approve: boolean) => {
    setBusy(true)
    setCardError('')
    try {
      await decide(approval.id, approver, approve, approve ? '核对后同意' : '金额与订单不符,拒绝')
      await refreshApprovals()
      await refreshAudit()
    } catch (error) {
      setCardError(error instanceof Error ? error.message : String(error))
    } finally {
      setBusy(false)
    }
  }

  const loadBench = async () => {
    setBenchLoading(true)
    try {
      setBench(await runBench())
    } finally {
      setBenchLoading(false)
    }
  }

  useEffect(() => {
    void listPolicy().then(setPolicies)
    void refreshApprovals()
    void refreshAudit()
  }, [])

  return (
    <div className="page">
      <header className="top">
        <div>
          <p className="kicker">Day 07 · 审批闸门</p>
          <h1>Agent 不能自己动钱</h1>
          <p className="lede">
            工具按风险分级,超额度挂起等人工确认;审批卡片给的是后果不是 JSON;
            审批通过后参数再变,hash 对不上就拒绝执行。
          </p>
        </div>
        <div className="status">
          <span className="dot" data-ok={audit.chainValid} />
          <div>
            <b>审计链{audit.chainValid ? '完整' : '已断'}</b>
            <small>
              {audit.size} 条 · head {audit.head.slice(0, 10)}…
            </small>
          </div>
        </div>
      </header>

      <section className="runner">
        <input className="ask" value={question} onChange={(e) => setQuestion(e.target.value)} />
        <button className="primary" onClick={run}>
          发起一次退款
        </button>
        <span className="stream" data-live={streamState === '直播中'}>
          {streamState}
        </span>
        {runId && <span className="runid mono">{runId}</span>}
      </section>

      <div className="grid">
        <aside className="side">
          <h2>策略表</h2>
          <ul className="policies">
            {policies.map((policy) => (
              <li key={policy.tool}>
                <div className="p-head">
                  <code>{policy.tool}</code>
                  <span className="tag" data-risk={policy.risk}>
                    {policy.risk}
                  </span>
                </div>
                <p className="p-note">{policy.note}</p>
                <p className="p-meta">
                  {policy.mode === 'NEVER' && '直接放行'}
                  {policy.mode === 'ALWAYS' && '一律审批'}
                  {policy.mode === 'ABOVE_LIMIT' && `≤ ${policy.autoLimit} 自动,超出审批`}
                  {policy.roles.length > 0 && ` · ${policy.roles.join('/')}`}
                </p>
              </li>
            ))}
          </ul>
        </aside>

        <main>
          <EventFeed events={events} />
        </main>

        <aside className="side">
          <h2>待审批 {pending.length}</h2>
          {pending.map((approval) => (
            <ApprovalCard
              key={approval.id}
              approval={approval}
              approver={approver}
              busy={busy}
              error={cardError}
              onApprover={setApprover}
              onDecide={(approve) => onDecide(approval, approve)}
            />
          ))}
          {!pending.length && <p className="hint">没有待审批。发起一次退款,它会出现在这里。</p>}
        </aside>
      </div>

      <BenchPanel result={bench} loading={benchLoading} onRun={loadBench} />
    </div>
  )
}
