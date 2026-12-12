import { useEffect, useMemo, useState } from 'react'
import { api, MODE_LABEL, num, pct, yuan, type ChurnRow, type KRow, type Row, type Trace, type VagueRow } from './api'

export default function App() {
  const [summary, setSummary] = useState('')
  const [trace, setTrace] = useState<Trace | null>(null)
  const [matrix, setMatrix] = useState<Row[]>([])
  const [kRows, setKRows] = useState<KRow[]>([])
  const [churn, setChurn] = useState<ChurnRow[]>([])
  const [vague, setVague] = useState<VagueRow[]>([])
  const [mode, setMode] = useState('RAG_STABLE')
  const [k, setK] = useState(8)
  const [session, setSession] = useState(2)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  async function replay(nextMode = mode, nextK = k, nextSession = session) {
    setLoading(true)
    setError('')
    try {
      setTrace(await api.replay(nextMode, nextK, nextSession))
    } catch (e) {
      setError(String(e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    let alive = true
    ;(async () => {
      const s = await api.summary()
      if (!alive) return
      setSummary(s.text)
      setMatrix(await api.matrix())
      setKRows(await api.kSweep())
      setChurn(await api.churn())
      setVague(await api.vague())
      await replay()
    })()
    return () => {
      alive = false
    }
  }, [])

  const maxInput = useMemo(
    () => Math.max(1, ...(trace?.steps.map((s) => s.inputTokens) ?? [1])),
    [trace]
  )
  const kMaxCost = useMemo(() => Math.max(1, ...kRows.map((r) => r.costPer1k)), [kRows])
  const churnMaxCost = useMemo(() => Math.max(1, ...churn.map((r) => r.costPer1k)), [churn])

  const bestRow = useMemo(() => {
    let best = ''
    let score = -1
    for (const r of matrix) {
      const s = r.successRate / Math.max(0.01, r.costPer1k)
      if (s > score) {
        score = s
        best = r.config
      }
    }
    return best
  }, [matrix])

  return (
    <div className="wrap">
      <h1>Day 12 · 工具集装载台</h1>
      <p className="sub">{summary}</p>

      <div className="hint">
        工具块在请求的第 0 个字节。所以“换一个工具”从来不是换一句话,是把后面的系统提示词和全部历史
        一起作废重读。这张台子上的四个实验,量的都是这件事的账。
      </div>

      <div className="panel">
        <h2>会话回放 · 每一步的缓存账</h2>
        <div className="controls">
          <label className="field">
            策略
            <select
              value={mode}
              onChange={(e) => {
                setMode(e.target.value)
                replay(e.target.value, k, session)
              }}
            >
              {Object.keys(MODE_LABEL).map((m) => (
                <option key={m} value={m}>
                  {MODE_LABEL[m]}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            top-K
            <input
              type="number"
              min={1}
              max={32}
              value={k}
              onChange={(e) => {
                const v = Number(e.target.value)
                setK(v)
                replay(mode, v, session)
              }}
            />
          </label>
          <label className="field">
            会话编号
            <input
              type="number"
              min={0}
              max={59}
              value={session}
              onChange={(e) => {
                const v = Number(e.target.value)
                setSession(v)
                replay(mode, k, v)
              }}
            />
          </label>
          <button disabled={loading} onClick={() => replay()}>
            {loading ? '计算中…' : '重算'}
          </button>
          <span className="sub" style={{ margin: 0 }}>
            {trace ? `${trace.sessionId} · ${trace.topic} · ${trace.config}` : ''}
          </span>
        </div>

        {error && (
          <p className="note" style={{ color: 'var(--bad)' }}>
            {error}
          </p>
        )}

        {trace && (
          <table style={{ marginTop: 12 }}>
            <thead>
              <tr>
                <th>轮</th>
                <th>用户说了什么</th>
                <th>工具数</th>
                <th>工具 tok</th>
                <th>输入 tok</th>
                <th>缓存 tok</th>
                <th>命中</th>
                <th>变更</th>
                <th>覆盖</th>
                <th>成本</th>
                <th>延迟</th>
              </tr>
            </thead>
            <tbody>
              {trace.steps.map((s) => (
                <tr key={s.turn} className={s.requiredCovered ? '' : 'bad-row'}>
                  <td>{s.turn}</td>
                  <td style={{ textAlign: 'left', whiteSpace: 'normal' }}>
                    {s.query}
                    {s.vague && <span className="tag deg">模糊</span>}
                  </td>
                  <td>{s.tools.length}</td>
                  <td>{num(s.toolTokens)}</td>
                  <td>{num(s.inputTokens)}</td>
                  <td>{num(s.cachedTokens)}</td>
                  <td>{s.cachePct.toFixed(1)}%</td>
                  <td>{s.changed ? '是' : '—'}</td>
                  <td>
                    <span className={s.requiredCovered ? 'tag ev' : 'tag miss'}>
                      {s.requiredCovered ? '够用' : '缺工具'}
                    </span>
                  </td>
                  <td>{yuan(s.costYuan)}</td>
                  <td>{s.ms} ms</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}

        {trace && (
          <div style={{ marginTop: 12 }}>
            {trace.steps.map((s) => (
              <div key={'bar' + s.turn} style={{ marginBottom: 8 }}>
                <div className="bar" style={{ height: 22 }}>
                  <div
                    className="seg"
                    style={{
                      width: `${(s.cachedTokens / maxInput) * 100}%`,
                      background: 'var(--good)'
                    }}
                  >
                    {s.cachedTokens > 400 ? `缓存 ${num(s.cachedTokens)}` : ''}
                  </div>
                  <div
                    className="seg"
                    style={{
                      width: `${((s.inputTokens - s.cachedTokens) / maxInput) * 100}%`,
                      background: 'var(--k-retrieval)'
                    }}
                  >
                    {s.inputTokens - s.cachedTokens > 400 ? `原价 ${num(s.inputTokens - s.cachedTokens)}` : ''}
                  </div>
                </div>
              </div>
            ))}
            <div className="legend">
              <span>
                <i style={{ background: 'var(--good)' }} />
                命中缓存(0.1x)
              </span>
              <span>
                <i style={{ background: 'var(--k-retrieval)' }} />
                按原价重读
              </span>
              <span>
                本会话合计 {yuan(trace.totalCostYuan)} · 命中 {trace.cachePct}% · 变更 {trace.changes} 次
              </span>
            </div>
          </div>
        )}
      </div>

      <div className="panel">
        <h2>表 1 · 七种装载策略 × 240 轮</h2>
        <table>
          <thead>
            <tr>
              <th>配置</th>
              <th>成功</th>
              <th>成功率</th>
              <th>误伤</th>
              <th>缺失</th>
              <th>重试</th>
              <th>工具数</th>
              <th>工具 tok</th>
              <th>输入 tok</th>
              <th>命中</th>
              <th>元/千轮</th>
              <th>变更/千</th>
              <th>延迟</th>
            </tr>
          </thead>
          <tbody>
            {matrix.map((r) => (
              <tr key={r.config} className={r.config === bestRow ? 'best' : ''}>
                <td>{r.config}</td>
                <td>{r.success}</td>
                <td>{pct(r.successRate)}</td>
                <td>{r.harmful}</td>
                <td>{r.absent}</td>
                <td>{r.retried}</td>
                <td>{r.avgTools.toFixed(0)}</td>
                <td>{num(r.avgToolTokens)}</td>
                <td>{num(r.avgInputTokens)}</td>
                <td>{r.cacheHitPct.toFixed(1)}%</td>
                <td>{r.costPer1k.toFixed(1)}</td>
                <td>{r.churnPer1k.toFixed(0)}</td>
                <td>{r.avgMs} ms</td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="note">
          “误伤”是调错了工具(比如要查退款单调了撤销);“缺失”是手里根本没有这个工具,模型老实说了。
          前者比后者贵得多 —— 它可能已经把钱动了。
        </p>
      </div>

      <div className="grid">
        <div className="panel">
          <h2>表 2 · K 值扫描</h2>
          <table>
            <thead>
              <tr>
                <th>K</th>
                <th>召回</th>
                <th>工具 tok</th>
                <th>成功率</th>
                <th>误伤</th>
                <th>元/千轮</th>
              </tr>
            </thead>
            <tbody>
              {kRows.map((r) => (
                <tr key={r.k}>
                  <td>{r.k}</td>
                  <td>{pct(r.recall)}</td>
                  <td>{num(r.avgToolTokens)}</td>
                  <td>{pct(r.successRate)}</td>
                  <td>{r.harmful}</td>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, justifyContent: 'flex-end' }}>
                      <span>{r.costPer1k.toFixed(1)}</span>
                      <span
                        style={{
                          display: 'inline-block',
                          height: 8,
                          width: (r.costPer1k / kMaxCost) * 70,
                          background: 'var(--k-tool)',
                          borderRadius: 2
                        }}
                      />
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="note">召回在 K=8 就到顶了;再往上加的每 1000 token,买到的只有误伤。</p>
        </div>

        <div className="panel">
          <h2>表 3 · 工具集变更率</h2>
          <table>
            <thead>
              <tr>
                <th>变更率</th>
                <th>命中</th>
                <th>平均输入</th>
                <th>元/千轮</th>
                <th>延迟</th>
              </tr>
            </thead>
            <tbody>
              {churn.map((r) => (
                <tr key={r.churnRate}>
                  <td>{pct(r.churnRate, 0)}</td>
                  <td>{r.cacheHitPct.toFixed(1)}%</td>
                  <td>{num(r.avgUncachedTokens)}</td>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, justifyContent: 'flex-end' }}>
                      <span>{r.costPer1k.toFixed(1)}</span>
                      <span
                        style={{
                          display: 'inline-block',
                          height: 8,
                          width: (r.costPer1k / churnMaxCost) * 70,
                          background: 'var(--bad)',
                          borderRadius: 2
                        }}
                      />
                    </div>
                  </td>
                  <td>{r.avgMs} ms</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="note">固定 8 个工具、只让最后一个以概率 p 变。p=100% 时省下的 token 一分钱没省下来。</p>
        </div>
      </div>

      <div className="panel">
        <h2>表 4 · 模糊追问占比 → 核心集的回本点</h2>
        <table>
          <thead>
            <tr>
              <th>模糊追问占比</th>
              <th>T2 成功率</th>
              <th>T2 误伤</th>
              <th>T2 缺失</th>
              <th>T2 元/千轮</th>
              <th>T6 成功率</th>
              <th>T6 误伤</th>
              <th>T6 缺失</th>
              <th>T6 元/千轮</th>
            </tr>
          </thead>
          <tbody>
            {vague.map((r) => (
              <tr key={r.vagueRate}>
                <td>{pct(r.vagueRate, 0)}</td>
                <td>{pct(r.ragSuccess)}</td>
                <td>{r.ragHarmful}</td>
                <td>{r.ragAbsent}</td>
                <td>{r.ragCost.toFixed(1)}</td>
                <td style={{ color: r.coreSuccess > r.ragSuccess ? 'var(--good)' : 'var(--ink-3)' }}>
                  {pct(r.coreSuccess)}
                </td>
                <td>{r.coreHarmful}</td>
                <td>{r.coreAbsent}</td>
                <td>{r.coreCost.toFixed(1)}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="note">
          T2 = 纯检索 top8 + id 序;T6 = 核心 12 + top6 + 粘性 + 重试。
          模糊追问占 5% 时,核心集纯粹是税;占到 35%,它是唯一能兜住“刚才那个”的东西。
        </p>
      </div>
    </div>
  )
}
