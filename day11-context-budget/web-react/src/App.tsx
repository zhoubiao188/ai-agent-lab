import { useEffect, useMemo, useState } from 'react'
import {
  api,
  KIND_COLOR,
  KIND_LABEL,
  REASON_LABEL,
  pct,
  type Assemble,
  type AssembleReq,
  type ContextRow,
  type CurveRow,
  type RouterRow,
  type Session
} from './api'

const POLICIES = [
  { value: 'FULL', label: 'C0 全量直塞' },
  { value: 'TAIL', label: 'C1 尾部截断' },
  { value: 'PRIORITY', label: 'C2 分数淘汰' },
  { value: 'PRIORITY_SUMMARY', label: 'C3 淘汰 + 摘要' },
  { value: 'STABLE_PREFIX', label: 'C4 稳定前缀 + 缓存' }
]

const KIND_ORDER = ['SYSTEM', 'TOOL_SCHEMA', 'MEMORY', 'SUMMARY', 'RETRIEVAL', 'TURN', 'QUESTION']

function Curve({ rows }: { rows: CurveRow[] }) {
  if (!rows.length) return null
  const w = 600
  const h = 200
  const padL = 46
  const padB = 24
  const padT = 12
  const maxY = Math.max(...rows.map((r) => r.cumulativeRaw)) * 1.05
  const stepX = (w - padL - 12) / (rows.length - 1)
  const x = (i: number) => padL + i * stepX
  const y = (v: number) => padT + (h - padT - padB) * (1 - v / maxY)
  const path = (key: 'cumulativeRaw' | 'cumulativeBudgeted') =>
    rows.map((r, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(r[key]).toFixed(1)}`).join(' ')

  return (
    <>
      <svg className="chart" viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="none">
        {[0, 0.5, 1].map((f) => (
          <line key={f} className="axis" x1={46} y1={y(maxY * f)} x2={w - 12} y2={y(maxY * f)} />
        ))}
        {[0, 0.5, 1].map((f) => (
          <text key={`t${f}`} className="axis-text" x={4} y={y(maxY * f) + 3}>
            {(maxY * f).toFixed(2)}
          </text>
        ))}
        <path className="curve-raw" d={path('cumulativeRaw')} />
        <path className="curve-budget" d={path('cumulativeBudgeted')} />
        {rows.map((r, i) => (
          <circle key={i} className="curve-dot" cx={x(i)} cy={y(r.cumulativeBudgeted)} r={2.6} />
        ))}
        {rows
          .filter((r) => r.turn === 1 || r.turn % 3 === 0)
          .map((r) => (
            <text key={`x${r.turn}`} className="axis-text" x={x(rows.indexOf(r))} y={h - 6}>
              {r.turn}
            </text>
          ))}
      </svg>
      <div className="legend">
        <span>
          <i style={{ background: 'var(--bad)' }} />
          全量重发
        </span>
        <span>
          <i style={{ background: 'var(--good)' }} />
          预算 + 缓存
        </span>
      </div>
    </>
  )
}

export default function App() {
  const [session, setSession] = useState<Session | null>(null)
  const [result, setResult] = useState<Assemble | null>(null)
  const [curve, setCurve] = useState<CurveRow[]>([])
  const [ctxRows, setCtxRows] = useState<ContextRow[]>([])
  const [routerRows, setRouterRows] = useState<RouterRow[]>([])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  const [req, setReq] = useState<AssembleReq>({
    budget: 2800,
    policy: 'STABLE_PREFIX',
    useCache: true,
    prefixNonce: false,
    tier: 'LARGE',
    autoRoute: false
  })

  const patch = (p: Partial<AssembleReq>) => setReq((r) => ({ ...r, ...p }))

  async function run(next?: Partial<AssembleReq>) {
    const body = { ...req, ...next }
    setLoading(true)
    setError('')
    try {
      setResult(await api.assemble(body))
    } catch (e) {
      setError(String(e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    ;(async () => {
      const s = await api.session()
      setSession(s)
      const r = await api.assemble({ ...req })
      setResult(r)
      setCurve(await api.curve())
      setCtxRows(await api.context())
      setRouterRows(await api.router())
    })()
  }, [])

  const segments = useMemo(() => {
    if (!result) return []
    return KIND_ORDER.filter((k) => (result.tokensByKind[k] ?? 0) > 0).map((k) => ({
      kind: k,
      tokens: result.tokensByKind[k]
    }))
  }, [result])

  const barMax = result ? Math.max(result.tokens, result.budget) : 1
  const saving = result ? 1 - result.costPer1k / result.fullCostPer1k : 0

  return (
    <div className="wrap">
      <h1>上下文预算台 · 装配 / 缓存 / 路由(React)</h1>
      <p className="sub">
        同一份上下文({session?.rawTokens ?? 0} token),换策略、换预算、换档位,看钱和正确率怎么变。连点两次「装配」看缓存命中,
        打开「前缀塞追踪号」看命中率归零。
      </p>

      {session && (
        <div className="hint">
          当前任务:{session.question} · 真实难度 D{session.difficulty} · 需要证据{' '}
          {session.requiredEvidence.join('、')}
          {session.needsMemory ? ' · 依赖记忆摘要' : ''}
        </div>
      )}

      <div className="panel">
        <h2>装配参数</h2>
        <div className="controls">
          <label className="field">
            预算 token
            <input
              type="range"
              min={800}
              max={6000}
              step={100}
              value={req.budget}
              onChange={(e) => patch({ budget: Number(e.target.value) })}
            />
            <span className="mono">{req.budget}</span>
          </label>
          <label className="field">
            策略
            <select value={req.policy} onChange={(e) => patch({ policy: e.target.value })}>
              {POLICIES.map((p) => (
                <option key={p.value} value={p.value}>
                  {p.label}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            档位
            <select
              value={req.tier}
              disabled={req.autoRoute}
              onChange={(e) => patch({ tier: e.target.value })}
            >
              {(session?.tiers ?? []).map((t) => (
                <option key={t.code} value={t.code.toUpperCase()}>
                  {t.code.toUpperCase()} · 能力 {t.capability} · 窗口 {t.attentionWindow} · {t.inputPrice}元/M
                </option>
              ))}
            </select>
          </label>
          <label className="switch">
            <input
              type="checkbox"
              checked={req.useCache}
              onChange={(e) => patch({ useCache: e.target.checked })}
            />
            前缀缓存
          </label>
          <label className="switch">
            <input
              type="checkbox"
              checked={req.prefixNonce}
              onChange={(e) => patch({ prefixNonce: e.target.checked })}
            />
            前缀塞追踪号
          </label>
          <label className="switch">
            <input
              type="checkbox"
              checked={req.autoRoute}
              onChange={(e) => patch({ autoRoute: e.target.checked })}
            />
            分级路由
          </label>
          <button disabled={loading} onClick={() => run()}>
            {loading ? '装配中…' : '装配'}
          </button>
          <button
            className="ghost"
            onClick={async () => {
              await api.resetCache()
              await run()
            }}
          >
            重置缓存
          </button>
        </div>
        {error && (
          <p className="note" style={{ color: 'var(--bad)' }}>
            {error}
          </p>
        )}
      </div>

      {result && (
        <div className="grid">
          <div className="panel">
            <h2>预算条 · 实际装进模型的内容</h2>
            <div className="bar">
              {segments.map((s) => (
                <div
                  key={s.kind}
                  className="seg"
                  title={`${KIND_LABEL[s.kind]} ${s.tokens} token`}
                  style={{ width: `${(s.tokens / barMax) * 100}%`, background: KIND_COLOR[s.kind] }}
                >
                  {s.tokens > 220 ? KIND_LABEL[s.kind] : ''}
                </div>
              ))}
            </div>
            <div className="bar-scale">
              <span>0</span>
              <span>预算 {result.budget}</span>
              <span>原始 {result.rawTokens}</span>
            </div>
            <div className="legend">
              {segments.map((s) => (
                <span key={s.kind}>
                  <i style={{ background: KIND_COLOR[s.kind] }} />
                  {KIND_LABEL[s.kind]} {s.tokens}
                </span>
              ))}
            </div>
            <p className="note">
              实际 {result.tokens} token(省 {pct(result.savedRatio)}),被淘汰 {result.dropped.length} 条;前缀{' '}
              {result.prefixTokens} token,哈希 <code>{result.prefixHash}</code>
            </p>
          </div>

          <div className="panel">
            <h2>这一轮的账</h2>
            <div className="stats">
              <div className={`stat ${saving > 0.5 ? 'good' : 'warn'}`}>
                <b>{result.costPer1k.toFixed(2)} 元</b>
                <span>千次调用成本(全量直塞 {result.fullCostPer1k.toFixed(2)})</span>
              </div>
              <div className={`stat ${result.cacheHit ? 'good' : 'bad'}`}>
                <b>{result.cacheHit ? '命中' : '未命中'}</b>
                <span>前缀缓存,累计命中率 {pct(result.cacheHitRate)}</span>
              </div>
              <div className="stat">
                <b>{Math.round(result.latencyMs)} ms</b>
                <span>预估延迟(全量 {Math.round(result.fullLatencyMs)} ms)</span>
              </div>
              <div className={`stat ${result.tier === 'large' ? 'bad' : 'good'}`}>
                <b>{result.tier}</b>
                <span>
                  路由给 {result.routedFrom} · 分数 {result.routeScore}
                </span>
              </div>
            </div>
            <p className="note">{result.routeReason}</p>
            <p className="note">
              关键证据:
              {(session?.requiredEvidence ?? []).map((id) => (
                <span key={id} style={{ marginRight: 8 }}>
                  <code>{id}</code>
                  <span
                    className={`tag ${
                      result.evidence[id] === 'FULL' ? 'ev' : result.evidence[id] === 'DEGRADED' ? 'deg' : 'miss'
                    }`}
                  >
                    {result.evidence[id]}
                  </span>
                </span>
              ))}
              <br />
              记忆摘要{' '}
              <span className={`tag ${result.memoryKept ? 'ev' : 'miss'}`}>
                {result.memoryKept ? '保留' : '已丢'}
              </span>
              {result.needsMemory && <span className="note"> · 这个任务丢了记忆就答不了</span>}
            </p>
          </div>
        </div>
      )}

      {result && (
        <div className="grid">
          <div className="panel">
            <h2>
              片段明细({result.kept.length} 保留 / {result.dropped.length} 淘汰)
            </h2>
            <div className="items">
              {result.kept.map((it) => (
                <div key={it.id} className="row">
                  <span className="tag">{KIND_LABEL[it.kind]}</span>
                  <span>
                    <code>{it.id}</code>
                    {session?.requiredEvidence.includes(it.id) && (
                      <span className="tag ev" style={{ marginLeft: 6 }}>
                        证据
                      </span>
                    )}
                  </span>
                  <span style={{ textAlign: 'right' }}>{it.tokens}</span>
                </div>
              ))}
              {result.dropped.map((it) => (
                <div key={`d-${it.id}`} className="row dropped">
                  <span className="tag">{KIND_LABEL[it.kind]}</span>
                  <span>
                    <code>{it.id}</code> · {REASON_LABEL[it.reason] ?? it.reason}
                  </span>
                  <span style={{ textAlign: 'right' }}>{it.tokens}</span>
                </div>
              ))}
            </div>
          </div>

          <div className="panel">
            <h2>12 轮会话的累计成本</h2>
            <Curve rows={curve} />
            <p className="note">
              12 轮累计:全量 {curve.length ? curve[curve.length - 1].cumulativeRaw.toFixed(2) : 0} 元,预算{' '}
              {curve.length ? curve[curve.length - 1].cumulativeBudgeted.toFixed(2) : 0} 元。每一轮都在为前面所有轮付费,
              所以累计成本是二次的。
            </p>
          </div>
        </div>
      )}

      <div className="panel">
        <h2>评测一 · 装配策略 × 200 任务</h2>
        <table>
          <thead>
            <tr>
              <th>配置</th>
              <th>成功率</th>
              <th>证据丢</th>
              <th>记忆丢</th>
              <th>降级</th>
              <th>溢出</th>
              <th>平均输入</th>
              <th>省 token</th>
              <th>缓存命中</th>
              <th>元/千次</th>
              <th>p95 ms</th>
            </tr>
          </thead>
          <tbody>
            {ctxRows.map((r) => (
              <tr key={r.config} className={r.successRate > 0.9 ? 'best' : ''}>
                <td>{r.config}</td>
                <td>{pct(r.successRate)}</td>
                <td>{r.missingEvidence}</td>
                <td>{r.memoryLost}</td>
                <td>{r.degraded}</td>
                <td>{r.distracted}</td>
                <td>{r.avgInputTokens}</td>
                <td>{pct(r.tokenSavePct)}</td>
                <td>{pct(r.cacheHitPct)}</td>
                <td>{r.costPer1k.toFixed(1)}</td>
                <td>{r.p95Ms.toFixed(0)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="panel">
        <h2>评测二 · 用哪个模型 × 400 任务</h2>
        <table>
          <thead>
            <tr>
              <th>策略</th>
              <th>成功率</th>
              <th>判小</th>
              <th>判大</th>
              <th>升级</th>
              <th>救回</th>
              <th>能力失败</th>
              <th>溢出</th>
              <th>元/千次</th>
              <th>成本指数</th>
              <th>p95 ms</th>
            </tr>
          </thead>
          <tbody>
            {routerRows.map((r) => (
              <tr
                key={r.strategy}
                className={
                  r.strategy.includes('收紧') ? 'best' : r.strategy.includes('小模型') ? 'bad-row' : ''
                }
              >
                <td>{r.strategy}</td>
                <td>{pct(r.successRate)}</td>
                <td>{r.misrouteUnder}</td>
                <td>{r.misrouteOver}</td>
                <td>{r.escalated}</td>
                <td>{r.escalateSuccess}</td>
                <td>{r.capFail}</td>
                <td>{r.distractFail}</td>
                <td>{r.avgCostPer1k.toFixed(2)}</td>
                <td>{r.costVsLarge.toFixed(0)}</td>
                <td>{r.p95Ms.toFixed(0)}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="note">
          成本指数 100 = 全用大模型。把小模型塞到 87% 窗口,成功率掉 7 个点而且升级重试也救不回来 ——「漏看了」不会报错。
        </p>
      </div>
    </div>
  )
}
