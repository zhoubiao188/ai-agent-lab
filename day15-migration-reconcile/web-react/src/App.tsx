import { useEffect, useState } from 'react'
import {
  api,
  OUTCOME_LABEL,
  SCENARIO_LABEL,
  type DrainRow,
  type DriftRow,
  type EventResult,
  type MatrixRow,
  type Outcome,
  type PolicyInfo,
  type QueryRow,
  type ScenarioInfo,
  type StrategyInfo
} from './api'

type Tab = 'matrix' | 'query' | 'drain' | 'drift' | 'replay'

const SCENS = ['S1', 'S2', 'S3', 'S4', 'S5', 'S6', 'S7']

const SHORT: Record<Outcome, string> = {
  OK: '正确',
  DUPLICATE: '重复',
  WRONG_AMOUNT: '金额错',
  SILENT_LOSS: '丢单',
  WRONG_EFFECT: '语义错',
  STUCK: '卡住',
  MANUAL: '人工'
}

function tone(o: Outcome): string {
  if (o === 'OK') return 'ok'
  if (o === 'DUPLICATE' || o === 'WRONG_AMOUNT' || o === 'WRONG_EFFECT') return 'bad'
  if (o === 'SILENT_LOSS') return 'warn'
  return 'mute'
}

function badTotal(row: QueryRow, qi: number): number {
  const b = row.bad[qi] || [0, 0, 0]
  return b[0] + b[1] + b[2]
}

function badText(row: QueryRow, qi: number): string {
  const b = row.bad[qi] || [0, 0, 0]
  const parts: string[] = []
  if (b[0]) parts.push('重复 ' + b[0])
  if (b[1]) parts.push('丢单 ' + b[1])
  if (b[2]) parts.push('挂起 ' + b[2])
  return parts.length ? parts.join(' · ') : '无'
}

export default function App() {
  const [tab, setTab] = useState<Tab>('matrix')
  const [err, setErr] = useState('')
  const [matrix, setMatrix] = useState<MatrixRow[]>([])
  const [query, setQuery] = useState<QueryRow[]>([])
  const [drain, setDrain] = useState<DrainRow[]>([])
  const [drift, setDrift] = useState<DriftRow[]>([])
  const [scenarios, setScenarios] = useState<ScenarioInfo[]>([])
  const [strategies, setStrategies] = useState<StrategyInfo[]>([])
  const [policies, setPolicies] = useState<PolicyInfo[]>([])

  const [rScenario, setRScenario] = useState('S1')
  const [rStrategy, setRStrategy] = useState('C2_LOOKUP')
  const [rTimeout, setRTimeout] = useState(0)
  const [rPolicy, setRPolicy] = useState('P4_RETRY_SAME_KEY')
  const [result, setResult] = useState<EventResult | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    Promise.all([
      api.matrix(),
      api.queryTimeout(),
      api.drain(),
      api.drift(),
      api.scenarios(),
      api.strategies(),
      api.policies()
    ])
      .then((r) => {
        setMatrix(r[0])
        setQuery(r[1])
        setDrain(r[2])
        setDrift(r[3])
        setScenarios(r[4])
        setStrategies(r[5])
        setPolicies(r[6])
      })
      .catch((e) => setErr(String(e)))
  }, [])

  async function runReplay() {
    setBusy(true)
    setErr('')
    try {
      setResult(await api.replay(rScenario, rStrategy, rTimeout, rPolicy))
    } catch (e) {
      setErr(String(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="app">
      <header className="top">
        <div>
          <h1>跨版本迁移的状态对账</h1>
          <p className="sub">摘要带不走「做到一半的工具调用」：交班单 · 到岸三态对账 · 契约适配 · 遗留排空 · epoch 栅栏</p>
        </div>
        <span className="tag">Day 15 · Java 17 + Spring Boot 3 + React 18</span>
      </header>

      <nav className="tabs">
        <button className={tab === 'matrix' ? 'on' : ''} onClick={() => setTab('matrix')}>表 1 · 五档配置 × 七类场景</button>
        <button className={tab === 'query' ? 'on' : ''} onClick={() => setTab('query')}>表 2 · 对账查询超时</button>
        <button className={tab === 'drain' ? 'on' : ''} onClick={() => setTab('drain')}>表 3 · 排水先行</button>
        <button className={tab === 'drift' ? 'on' : ''} onClick={() => setTab('drift')}>表 4 · 契约漂移</button>
        <button className={tab === 'replay' ? 'on' : ''} onClick={() => setTab('replay')}>交互回放</button>
      </nav>

      {err && <div className="err">{err}</div>}

      {tab === 'matrix' && (
        <section className="panel">
          <h2>表 1 · 五档配置 × 七类在途场景（每格 60 次，共 2,100 次迁移）</h2>
          <p className="lead">同一批地面真相，只换迁移协议。正确率从 C0 的 14.3% 抬到 C4 的 100%，每一档只多做一件事。</p>
          <div style={{ overflowX: 'auto' }}>
            <table>
              <thead>
                <tr>
                  <th>档</th>
                  <th>配置</th>
                  {SCENS.map((s) => <th key={s}>{s}</th>)}
                  <th className="num">正确</th>
                  <th className="num">重复</th>
                  <th className="num">金额错</th>
                  <th className="num">丢单</th>
                  <th className="num">卡住</th>
                  <th style={{ minWidth: 150 }}>正确率</th>
                </tr>
              </thead>
              <tbody>
                {matrix.map((r) => (
                  <tr key={r.code}>
                    <td className="mono"><b>{r.code}</b></td>
                    <td>{r.label}</td>
                    {r.cells.map((c, i) => (
                      <td key={i}><span className={'cell ' + tone(c)}>{SHORT[c]}</span></td>
                    ))}
                    <td className="num">{r.ok}</td>
                    <td className="num">{r.dup}</td>
                    <td className="num">{r.wrong}</td>
                    <td className="num">{r.loss}</td>
                    <td className="num">{r.stuck}</td>
                    <td>
                      <div className={'bar' + (r.okPct < 60 ? ' bad' : '')}>
                        <i style={{ width: r.okPct + '%' }} />
                      </div>
                      <span className="small mono">{r.okPct.toFixed(1)}% / {r.total}</span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="legend">
            <span style={{ color: 'var(--good)' }}>正确</span>
            <span style={{ color: 'var(--bad)' }}>重复 / 金额错</span>
            <span style={{ color: 'var(--warn)' }}>丢单</span>
            <span style={{ color: 'var(--mute)' }}>卡住 / 人工</span>
            <span>S1 已扣未确认 · S2 已发未决已生效 · S3 已发未决未生效 · S4 已成台账丢失 · S5 单位漂移 · S6 工具下线 · S7 下线工具移交重投×2</span>
          </div>
        </section>
      )}

      {tab === 'query' && (
        <section className="panel">
          <h2>表 2 · 对账查询超时策略（固定 C3，6 场景 × 60 次 = 360 次/档）</h2>
          <p className="lead">账本查询也会超时。超时不是一个错误，是一个必须显式表态的分支：当它没发生会重复扣款，当它发生了会静默丢单。</p>
          <table>
            <thead>
              <tr>
                <th>策略</th>
                <th>超时处理</th>
                <th>出错形态</th>
                {[5, 15, 30].map((q) => <th key={q}>q = {q}%</th>)}
              </tr>
            </thead>
            <tbody>
              {query.map((r) => (
                <tr key={r.code}>
                  <td className="mono"><b>{r.code}</b></td>
                  <td>{r.label}</td>
                  <td><span className="badge mute">{r.shape}</span></td>
                  {r.rates.map((q, qi) => (
                    <td key={qi}>
                      <span className={'badge ' + (badTotal(r, qi) === 0 ? 'ok' : 'bad')}>{badTotal(r, qi)} 次</span>
                      <div className="small">{badText(r, qi)}</div>
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">重查 + 同键兜底（P4）把重复、丢单、挂起同时压到 0：超时不可怕，怕的是把超时当成一个确定的答案。</p>
        </section>
      )}

      {tab === 'drain' && (
        <section className="panel">
          <h2>表 3 · 排水先行：先等在途归零再搬家，最多等多久（400 次迁移时刻）</h2>
          <p className="lead">能排空就别带着在途搬家。等待上限越大，交班单越少，但用户这一回合的延迟越高；不设上限会被 1% 的人工审批拖成 6 小时。</p>
          <table>
            <thead>
              <tr>
                <th>等待上限</th>
                <th className="num">走交班单</th>
                <th style={{ minWidth: 170 }}>占比</th>
                <th className="num">p50 延迟</th>
                <th className="num">p95 延迟</th>
                <th className="num">最大延迟</th>
              </tr>
            </thead>
            <tbody>
              {drain.map((r) => (
                <tr key={r.window}>
                  <td><b>{r.window}</b></td>
                  <td className="num">{r.fallback} / {r.total}</td>
                  <td>
                    <div className="bar brand"><i style={{ width: r.fallbackPct + '%' }} /></div>
                    <span className="small mono">{r.fallbackPct.toFixed(1)}%</span>
                  </td>
                  <td className="num">{r.p50Sec}s</td>
                  <td className="num">{r.p95Sec}s</td>
                  <td className="num">{r.maxSec >= 3600 ? (r.maxSec / 3600).toFixed(0) + 'h' : r.maxSec + 's'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">推荐 60s：交班单从 54.3% 降到 5.5%，p95 只多等 60 秒；拉到 ∞ 只省掉最后 2%，max 却变成 21,600 秒。</p>
        </section>
      )}

      {tab === 'drift' && (
        <section className="panel">
          <h2>表 4 · 五类契约漂移 × 三种处理（每格 120 次）</h2>
          <p className="lead">最危险的不是改参数，是「同名同参、语义翻转」：schema 指纹 diff 一字不差，示例却从整单取消变成了只取消一件。</p>
          <table>
            <thead>
              <tr>
                <th>漂移</th>
                <th>v1 → v2 的改动</th>
                <th>指纹可见</th>
                <th>无处理</th>
                <th>契约适配器</th>
                <th>遗留排空</th>
              </tr>
            </thead>
            <tbody>
              {drift.map((r) => (
                <tr key={r.drift}>
                  <td><b>{r.drift}</b></td>
                  <td className="mono">{r.change}</td>
                  <td><span className={'badge ' + (r.detectable ? 'ok' : 'bad')}>{r.detectable ? '能' : '不能'}</span></td>
                  {[r.none, r.adapter, r.drain].map((o, i) => (
                    <td key={i}><span className={'cell ' + tone(o)}>{OUTCOME_LABEL[o]} {r.n}/{r.n}</span></td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">适配器救得了前四类，救不了下线工具（只能转人工）；遗留排空通道五类通吃，代价是旧执行器要留着排空队列。</p>
        </section>
      )}

      {tab === 'replay' && (
        <section className="panel">
          <h2>交互回放 · 选一个场景和一档配置，跑一次迁移</h2>
          <p className="lead">每一步都来自后端的确定性模拟：交班单内容、查账结果（APPLIED / NOT_APPLIED / 超时）、决策、扣款笔数与金额。</p>
          <div className="form">
            <div className="field">
              <label>在途场景</label>
              <select value={rScenario} onChange={(e) => setRScenario(e.target.value)}>
                {scenarios.map((s) => (
                  <option key={s.id} value={s.id}>{s.id} · {SCENARIO_LABEL[s.id] || s.label}</option>
                ))}
              </select>
            </div>
            <div className="field">
              <label>迁移配置</label>
              <select value={rStrategy} onChange={(e) => setRStrategy(e.target.value)}>
                {strategies.map((s) => (
                  <option key={s.id} value={s.id}>{s.code} · {s.label}</option>
                ))}
              </select>
            </div>
            <div className="field">
              <label>查账超时率</label>
              <select value={rTimeout} onChange={(e) => setRTimeout(Number(e.target.value))}>
                <option value={0}>0（账本正常）</option>
                <option value={0.15}>15%</option>
                <option value={1}>100%（必超时）</option>
              </select>
            </div>
            <div className="field">
              <label>超时策略</label>
              <select value={rPolicy} onChange={(e) => setRPolicy(e.target.value)}>
                {policies.map((p) => (
                  <option key={p.id} value={p.id}>{p.code} · {p.label}</option>
                ))}
              </select>
            </div>
            <button className="primary" disabled={busy} onClick={runReplay}>{busy ? '跑……' : '跑一次'}</button>
          </div>

          {result ? (
            <>
              <div className="result-head">
                <span className={'badge ' + tone(result.outcome)}>{OUTCOME_LABEL[result.outcome]}</span>
                <span className="big">{result.charges} 笔 · {(result.totalCents / 100).toFixed(2)} 元</span>
                <span className="small">期望：1 笔 / 12.00 元</span>
              </div>
              <pre className="trace">{result.trace.join('\n')}</pre>
              <div className="chips">
                <span className="chip">策略 {result.strategy}</span>
                <span className="chip">场景 {result.scenario}</span>
                <span className="chip">扣款 {result.charges} 笔</span>
                <span className="chip">合计 {result.totalCents} 分</span>
              </div>
            </>
          ) : (
            <p className="hint">提示：先试试 S4 × C1（台账丢失 + 盲重放 → 重复），再换 C2（资源水线回查 → 正确）；再试试 S7 × C3（双投 → 重复）和 C4（栅栏 → 正确）。</p>
          )}
        </section>
      )}
    </div>
  )
}
