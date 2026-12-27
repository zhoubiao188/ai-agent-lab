import { useEffect, useState } from 'react'
import {
  api,
  fmtSec,
  type CloseRow,
  type QuietRow,
  type ReplayResult,
  type RuleInfo,
  type SealRow,
  type ShapeInfo,
  type TombRow,
  type Verdict
} from './api'

type Tab = 'close' | 'seal' | 'quiet' | 'tomb' | 'replay'

function tone(v: Verdict): string {
  if (v === 'SAFE') return 'ok'
  if (v === 'PREMATURE') return 'bad'
  return 'warn'
}

function closeRate(r: CloseRow): number {
  return Math.round(((r.premature + r.hung) / 10) * 10) / 10
}

export default function App() {
  const [tab, setTab] = useState<Tab>('close')
  const [err, setErr] = useState('')

  const [close, setClose] = useState<CloseRow[]>([])
  const [seal, setSeal] = useState<SealRow[]>([])
  const [quiet, setQuiet] = useState<QuietRow[]>([])
  const [tomb, setTomb] = useState<TombRow[]>([])
  const [shapes, setShapes] = useState<ShapeInfo[]>([])
  const [rules, setRules] = useState<RuleInfo[]>([])

  const [rShape, setRShape] = useState('K3_ZOMBIE')
  const [rRule, setRRule] = useState('G3_RECONCILE')
  const [rAttempt, setRAttempt] = useState(0)
  const [result, setResult] = useState<ReplayResult | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    Promise.all([api.close(), api.seal(), api.quiet(), api.tombstone(), api.shapes(), api.rules()])
      .then((r) => {
        setClose(r[0])
        setSeal(r[1])
        setQuiet(r[2])
        setTomb(r[3])
        setShapes(r[4])
        setRules(r[5])
      })
      .catch((e) => setErr(String(e)))
  }, [])

  const picked = shapes.find((x) => x.id === rShape)
  const maxAttempt = picked ? Math.min(25, picked.weight * 10) : 1

  async function runReplay() {
    setBusy(true)
    setErr('')
    try {
      setResult(await api.replay(rShape, rRule, Number(rAttempt)))
    } catch (e) {
      setErr(String(e))
    } finally {
      setBusy(false)
    }
  }

  const tabs: { id: Tab; label: string }[] = [
    { id: 'close', label: '表 1 · 六档判空口径' },
    { id: 'seal', label: '表 2 · 封口策略' },
    { id: 'quiet', label: '表 3 · 静默窗 vs 逐笔销账' },
    { id: 'tomb', label: '表 4 · 墓碑保留期' },
    { id: 'replay', label: '交互回放' }
  ]

  return (
    <div className="app">
      <header className="top">
        <div>
          <h1>遗留排空通道什么时候能关</h1>
          <p className="sub">队列为空 ≠ 真的空了：判空口径 · 封口 · 静默窗 vs 逐笔销账 · 墓碑保留期</p>
        </div>
        <span className="tag">Day 16 · Java 17 + Spring Boot 3 + React 18</span>
      </header>

      <nav className="tabs">
        {tabs.map((t) => (
          <button key={t.id} className={tab === t.id ? 'on' : ''} onClick={() => setTab(t.id)}>
            {t.label}
          </button>
        ))}
      </nav>

      {err && <div className="err">{err}</div>}

      {tab === 'close' && (
        <section className="panel">
          <h2>表 1 · 六档判空口径 × 1,000 个待回收版本</h2>
          <p className="lead">
            每个版本恰好带着一笔「最后的在途调用」。六档口径面对同一批版本、同一组时间参数，只换「判空时看了哪几本账」。
          </p>
          <div style={{ overflowX: 'auto' }}>
            <table>
              <thead>
                <tr>
                  <th>口径</th>
                  <th>名称 / 比上一档多看了什么</th>
                  <th className="num">误关</th>
                  <th className="num">安全</th>
                  <th className="num">挂死</th>
                  <th style={{ minWidth: 150 }}>失手率</th>
                  <th className="num">平均关闭</th>
                  <th className="num">p95 关闭</th>
                  <th>误关漏掉的形态</th>
                </tr>
              </thead>
              <tbody>
                {close.map((r) => (
                  <tr key={r.code}>
                    <td className="mono">
                      <b>{r.code}</b>
                    </td>
                    <td>
                      <b>{r.name}</b>
                      <div className="small">{r.adds}</div>
                    </td>
                    <td className="num">
                      <span className={'badge ' + (r.premature > 0 ? 'bad' : 'ok')}>{r.premature}</span>
                    </td>
                    <td className="num">{r.safe}</td>
                    <td className="num">
                      {r.hung > 0 ? <span className="badge warn">{r.hung}</span> : <span className="small">0</span>}
                    </td>
                    <td>
                      <div className={'bar' + (r.premature + r.hung > 0 ? ' bad' : '')}>
                        <i style={{ width: closeRate(r) + '%' }} />
                      </div>
                      <span className="small mono">{((r.premature + r.hung) / 10).toFixed(1)}%</span>
                    </td>
                    <td className="num mono">{fmtSec(r.meanSec)}</td>
                    <td className="num mono">{fmtSec(r.p95Sec)}</td>
                    <td className="small">{r.forms || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="legend">
            {shapes.map((s) => (
              <span key={s.id} title={s.desc}>
                {s.code} {s.label} {s.weight}%
              </span>
            ))}
          </div>
          <p className="hint">
            G0 只看队列：88% 的版本关早了；一路加账，G4 逐笔销账只剩账外调用（10%）；G5 加上写前意图与 24h 静默窗才是 0
            误关。注意 G4 平均 4.3 分钟，比等回调（G2，20.6 分钟）和重查两次（G3，1.8 小时）都快。
          </p>
        </section>
      )}

      {tab === 'seal' && (
        <section className="panel">
          <h2>表 2 · 封口策略：排空通道还接不接新单（1,000 个版本，观察 30 天）</h2>
          <p className="lead">
            旧客户端还在按衰减的速率打过来。排空通道继续接新单，「排空」就是一场追逐战：每接一单，终点往后推一截。
          </p>
          <table>
            <thead>
              <tr>
                <th>档</th>
                <th>策略</th>
                <th>宽限</th>
                <th className="num">30 天未排空</th>
                <th style={{ minWidth: 120 }}>占比</th>
                <th className="num">平均持有</th>
                <th className="num">p95 持有</th>
                <th className="num">排空期新收单 / 版</th>
              </tr>
            </thead>
            <tbody>
              {seal.map((r) => (
                <tr key={r.code}>
                  <td className="mono">
                    <b>{r.code}</b>
                  </td>
                  <td>{r.label}</td>
                  <td className="mono">{r.grace}</td>
                  <td className="num">
                    {r.notDrained} / {r.total}
                  </td>
                  <td>
                    <div className={'bar' + (r.notDrainedPct > 1 ? ' bad' : '')}>
                      <i style={{ width: Math.min(100, r.notDrainedPct * 4) + '%' }} />
                    </div>
                    <span className="small mono">{r.notDrainedPct.toFixed(1)}%</span>
                  </td>
                  <td className="num">{r.meanDays.toFixed(2)} 天</td>
                  <td className="num">{r.p95Days.toFixed(2)} 天</td>
                  <td className="num">
                    <span className={'badge ' + (r.meanNewCalls > 1 ? 'warn' : 'ok')}>{r.meanNewCalls.toFixed(2)}</span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">
            不封口：22.6% 的版本 30 天都排不空；宽限 24 小时：平均多持有 5 倍（3.29 天 vs 0.59 天）；立即封口：只排原始存量。
          </p>
        </section>
      )}

      {tab === 'quiet' && (
        <section className="panel">
          <h2>表 3 · 静默窗口扫描 vs 逐笔销账（1,000 个版本）</h2>
          <p className="lead">
            固定 G2 之后「看起来空了」。从最后一次可见活动起再静默 W 小时就关 —— 这条规则接得住那些不在任何计数器里的尾巴吗？
          </p>
          <table>
            <thead>
              <tr>
                <th>编号</th>
                <th>规则</th>
                <th>窗口</th>
                <th className="num">误关</th>
                <th style={{ minWidth: 150 }}>误关率</th>
                <th className="num">平均关闭</th>
                <th className="num">p95 关闭</th>
              </tr>
            </thead>
            <tbody>
              {quiet.map((r) => (
                <tr key={r.code}>
                  <td className="mono">
                    <b>{r.code}</b>
                  </td>
                  <td>{r.label}</td>
                  <td className="mono">{r.window}</td>
                  <td className="num">{r.premature}</td>
                  <td>
                    <div className={'bar' + (r.premature > 0 ? ' bad' : '')}>
                      <i style={{ width: r.prematurePct + '%' }} />
                    </div>
                    <span className="small mono">{r.prematurePct.toFixed(1)}%</span>
                  </td>
                  <td className="num mono">{fmtSec(r.meanSec)}</td>
                  <td className="num mono">{fmtSec(r.p95Sec)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint">
            静默窗从 1h 拉到 30 天（720 倍），误关从 25.6% 降到 0，平均关闭也从 1.3 小时涨到 30 天；逐笔销账不等静默，4.3
            分钟关完、误关只来自账外；加上写前意图与 24h 静默窗，1 天、0 误关。
          </p>
        </section>
      )}

      {tab === 'tomb' && (
        <section className="panel">
          <h2>表 4 · 墓碑保留期 × 三类迟到残余（1,000 个已关闭版本）</h2>
          <p className="lead">
            排空通道关了，残余不会跟着消失：通道回调会迟到，没升级的客户端会重试，审计会翻旧账。墓碑删早了，这些残余就只剩一个 404。
          </p>
          <div style={{ overflowX: 'auto' }}>
            <table>
              <thead>
                <tr>
                  <th>编号</th>
                  <th>保留期</th>
                  <th className="num">残余</th>
                  <th className="num">接住</th>
                  <th className="num">404</th>
                  <th style={{ minWidth: 150 }}>接住率</th>
                  <th className="num">受影响版本</th>
                  <th className="num">迟到回调</th>
                  <th className="num">旧客户端重试</th>
                  <th className="num">审计回查</th>
                </tr>
              </thead>
              <tbody>
                {tomb.map((r) => (
                  <tr key={r.code}>
                    <td className="mono">
                      <b>{r.code}</b>
                    </td>
                    <td>{r.label}</td>
                    <td className="num">{r.total}</td>
                    <td className="num">{r.caught}</td>
                    <td className="num">
                      <span className={'badge ' + (r.lost > 0 ? 'bad' : 'ok')}>{r.lost}</span>
                    </td>
                    <td>
                      <div className="bar">
                        <i style={{ width: r.caughtPct + '%' }} />
                      </div>
                      <span className="small mono">{r.caughtPct.toFixed(1)}%</span>
                    </td>
                    <td className="num">
                      <span className="badge mute">{r.affectedVersions} / 1000</span>
                    </td>
                    <td className="num mono">
                      {r.cbCaught}/{r.cbTotal}
                    </td>
                    <td className="num mono">
                      {r.retryCaught}/{r.retryTotal}
                    </td>
                    <td className="num mono">
                      {r.auditCaught}/{r.auditTotal}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="hint">
            关完就删：2,476 笔残余全 404，904 个版本受影响；留 30 天仍有 566 笔 404（416 个版本）；90 天 363 笔；365 天 147
            笔且全是审计回查 —— 回调与旧客户端重试 365 天内已清零。
          </p>
        </section>
      )}

      {tab === 'replay' && (
        <section className="panel">
          <h2>交互回放 · 选一种最后的在途调用和一档口径，看这次关闭怎么收场</h2>
          <p className="lead">
            每一行都来自后端的确定性模拟：世界线（真相）、口径看到什么、何时关闭、关后有没有事件落地。
          </p>
          <div className="form">
            <div className="field">
              <label>最后的在途调用（形态）</label>
              <select value={rShape} onChange={(e) => setRShape(e.target.value)}>
                {shapes.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.code} · {s.label}（{s.weight}%）
                  </option>
                ))}
              </select>
            </div>
            <div className="field">
              <label>判空口径</label>
              <select value={rRule} onChange={(e) => setRRule(e.target.value)}>
                {rules.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.code} · {r.label}
                  </option>
                ))}
              </select>
            </div>
            <div className="field">
              <label>换一个同形态的版本</label>
              <select value={rAttempt} onChange={(e) => setRAttempt(Number(e.target.value))}>
                {Array.from({ length: maxAttempt }, (_, k) => (
                  <option key={k} value={k}>
                    第 {k + 1} 个
                  </option>
                ))}
              </select>
            </div>
            <button className="primary" disabled={busy} onClick={runReplay}>
              {busy ? '跑……' : '跑一次'}
            </button>
          </div>

          {result ? (
            <>
              <div className="result-head">
                <span className={'badge ' + tone(result.verdict)}>{result.verdictLabel}</span>
                <span className="big">{result.closeText}</span>
                <span className="small">关闭时刻（从封口起）</span>
                {result.verdict === 'PREMATURE' && (
                  <span className="small">
                    漏掉的事件在 {result.missedText} 落地 · {result.missedForm}
                  </span>
                )}
              </div>
              <pre className="trace">{result.trace.join('\n')}</pre>
              <div className="chips">
                <span className="chip">
                  形态 {result.shape.slice(0, 2)} {result.shapeLabel}
                </span>
                <span className="chip">
                  口径 {result.rule.slice(0, 2)} {result.ruleLabel}
                </span>
                <span className="chip">关闭于 {result.closeText}</span>
              </div>
            </>
          ) : (
            <p className="hint">
              提示：先试 K3 僵尸 × G3（重查两次 → 误关），再换 G4（同键重放 → 安全关闭）；试试 K5 等回调 × G2
              的第 4 个版本（回调丢失 → 挂死）；最后试 K6 账外 × G4（仍误关）和 G5（安全关闭）。
            </p>
          )}
        </section>
      )}
    </div>
  )
}
