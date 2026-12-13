import { useEffect, useMemo, useState } from 'react'
import {
  api,
  type BlockView,
  type GrayRow,
  type RetentionRow,
  type RolloutRow,
  type WindowRow
} from './api'

type Tab = 'rollout' | 'retention' | 'window' | 'gray' | 'block'

const TABS: Array<{ id: Tab; label: string }> = [
  { id: 'rollout', label: '发布阶梯' },
  { id: 'retention', label: '变更账单' },
  { id: 'window', label: '发布窗口' },
  { id: 'gray', label: '灰度' },
  { id: 'block', label: '前缀查看器' }
]

const LAYOUTS = [
  { id: 'VERSION_FIRST', label: 'L0 版本号在最前' },
  { id: 'VERSION_TAIL', label: 'L1 版本号在尾' },
  { id: 'FROZEN_CONTRACT', label: 'L2 + 冻结纪律' },
  { id: 'FROZEN_DEPRECATED_TAIL', label: 'L3 + 弃用区' }
]

const pct = (v: number) => v.toFixed(1) + '%'
const yuan = (v: number) => v.toFixed(2)

export default function App() {
  const [tab, setTab] = useState<Tab>('rollout')
  const [err, setErr] = useState('')
  const [versions, setVersions] = useState(0)

  const [rows, setRows] = useState<RolloutRow[]>([])
  const [retention, setRetention] = useState<RetentionRow[]>([])
  const [windows, setWindows] = useState<WindowRow[]>([])
  const [grays, setGrays] = useState<GrayRow[]>([])

  const [layout, setLayout] = useState('FROZEN_DEPRECATED_TAIL')
  const [tombstone, setTombstone] = useState(true)
  const [version, setVersion] = useState(1)
  const [seed, setSeed] = useState(42)
  const [block, setBlock] = useState<BlockView | null>(null)

  const maxCost = useMemo(
    () => Math.max(1, ...rows.map((r) => r.costPer1k)),
    [rows]
  )

  useEffect(() => {
    let alive = true
    ;(async () => {
      try {
        const health = await api.health()
        const [r, t, w, g] = await Promise.all([
          api.rollout(),
          api.retention(),
          api.window(),
          api.gray()
        ])
        if (!alive) return
        setVersions(health.versions)
        setRows(r)
        setRetention(t)
        setWindows(w)
        setGrays(g)
      } catch (e) {
        if (alive) setErr(String(e))
      }
    })()
    return () => {
      alive = false
    }
  }, [])

  useEffect(() => {
    let alive = true
    api
      .block(version, layout, tombstone, seed)
      .then((b) => alive && setBlock(b))
      .catch((e) => alive && setErr(String(e)))
    return () => {
      alive = false
    }
  }, [version, layout, tombstone, seed])

  return (
    <div className="app">
      <header className="top">
        <div>
          <h1>工具集版本化控制台</h1>
          <p className="sub">
            一次工具块变更,到底谁付钱 · Day 13 · Spring Cloud 网关强制钉版本
          </p>
        </div>
        <div className="badge">
          <span className="dot" /> 已发布 v0 - v{versions}
        </div>
      </header>

      <nav className="tabs">
        {TABS.map((t) => (
          <button
            key={t.id}
            className={tab === t.id ? 'on' : ''}
            onClick={() => setTab(t.id)}
          >
            {t.label}
          </button>
        ))}
      </nav>

      {err && <p className="err">{err}</p>}

      {tab === 'rollout' && (
        <section className="panel">
          <h2>七种发布策略 · 60 天 / 每天 10,000 轮 / 6,000 活会话</h2>
          <p className="hint">
            每一行只比上一行多开一个开关。钱这一列只有三档 —— 因为它只有一个开关在省钱。
          </p>
          <table>
            <thead>
              <tr>
                <th>策略</th>
                <th>发布</th>
                <th>命中</th>
                <th>元 / 千轮</th>
                <th style={{ width: 140 }}>成本</th>
                <th>pin 错</th>
                <th>并存版本</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.name}>
                  <td>{r.name}</td>
                  <td className="num">{r.releases}</td>
                  <td className="num">{pct(r.hitPct)}</td>
                  <td className="num">{yuan(r.costPer1k)}</td>
                  <td>
                    <div className={'bar' + (r.costPer1k > 40 ? ' warn' : '')}>
                      <i style={{ width: (r.costPer1k / maxCost) * 100 + '%' }} />
                    </div>
                  </td>
                  <td className="num">
                    {r.pinErr > 0 ? <span className="tag bad">{r.pinErr}</span> : 0}
                  </td>
                  <td className="num">{r.maxVersions}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint" style={{ marginTop: 12 }}>
            价格模型:输入 12 元 / 百万 token,缓存命中按 1/10 计,输出 36 元 / 百万。
            pin 错 = 钉在老版本的会话调了一个已经被删掉的工具,线上表现是一次 500。
          </p>
        </section>
      )}

      {tab === 'retention' && (
        <section className="panel">
          <h2>一次变更之后,你的工具块还剩多少</h2>
          <p className="hint">
            60 次真实变更的平均。保留率 = 这次变更之后,还能按缓存价计费的那部分前缀。
          </p>
          <table>
            <thead>
              <tr>
                <th>变更类型</th>
                <th>次数</th>
                <th>L0 版本号在前</th>
                <th>L1 版本号在尾</th>
                <th>L2 + 冻结纪律</th>
                <th>L3 + 弃用区</th>
              </tr>
            </thead>
            <tbody>
              {retention.map((r) => (
                <tr key={r.type}>
                  <td>{r.type}</td>
                  <td className="num">{r.count}</td>
                  <td className="num">{pct(r.l0 * 100)}</td>
                  <td className="num">{pct(r.l1 * 100)}</td>
                  <td className="num">{pct(r.l2 * 100)}</td>
                  <td className="num">{pct(r.l3 * 100)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}

      {tab === 'window' && (
        <section className="panel">
          <h2>发布窗口:攒几天发一次</h2>
          <p className="hint">
            同一批 60 个改动,按窗口攒起来发。钉版本那一半是平的 —— 这就是重点。
          </p>
          <table>
            <thead>
              <tr>
                <th>窗口</th>
                <th>钉版本</th>
                <th>发布次数</th>
                <th>命中</th>
                <th>元 / 千轮</th>
                <th>发布期命中</th>
                <th>平均等待</th>
              </tr>
            </thead>
            <tbody>
              {windows.map((r, i) => (
                <tr key={i}>
                  <td>{r.batchDays} 天</td>
                  <td>
                    <span className={'tag' + (r.pin ? ' on' : '')}>
                      {r.pin ? '是' : '否'}
                    </span>
                  </td>
                  <td className="num">{r.releases}</td>
                  <td className="num">{pct(r.hitPct)}</td>
                  <td className="num">{yuan(r.costPer1k)}</td>
                  <td className="num">{pct(r.deployHitPct)}</td>
                  <td className="num">{r.avgWaitDays} 天</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}

      {tab === 'gray' && (
        <section className="panel">
          <h2>灰度比例 × 是否钉版本</h2>
          <p className="hint">
            钉版本的会话在灰度期只是"两批人各用各的版本";不钉版本的会话会被摇来摇去,
            每摇一次,它前面攒的历史全部作废。
          </p>
          <table>
            <thead>
              <tr>
                <th>灰度比例</th>
                <th>钉版本</th>
                <th>命中</th>
                <th>元 / 千轮</th>
                <th>pin 错</th>
                <th>并存版本</th>
              </tr>
            </thead>
            <tbody>
              {grays.map((r, i) => (
                <tr key={i}>
                  <td>{r.grayPct}%</td>
                  <td>
                    <span className={'tag' + (r.pin ? ' on' : ' bad')}>
                      {r.pin ? '是' : '否'}
                    </span>
                  </td>
                  <td className="num">{pct(r.hitPct)}</td>
                  <td className="num">{yuan(r.costPer1k)}</td>
                  <td className="num">
                    {r.pinErr > 0 ? <span className="tag bad">{r.pinErr}</span> : 0}
                  </td>
                  <td className="num">{r.maxVersions}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}

      {tab === 'block' && (
        <section className="panel">
          <h2>前缀查看器:点一下版本 +1,看前缀断在哪</h2>
          <p className="hint">
            段序就是缓存命中的顺序。key 是链式指纹 —— 前面变一个字节,后面内容没变也不可达。
          </p>

          <div className="controls">
            <label>
              排布
              <select value={layout} onChange={(e) => setLayout(e.target.value)}>
                {LAYOUTS.map((l) => (
                  <option key={l.id} value={l.id}>
                    {l.label}
                  </option>
                ))}
              </select>
            </label>
            <label>
              墓碑
              <select
                value={tombstone ? '1' : '0'}
                onChange={(e) => setTombstone(e.target.value === '1')}
              >
                <option value="1">留(可调)</option>
                <option value="0">不留(即删)</option>
              </select>
            </label>
            <label>
              版本 v{version}
              <input
                type="range"
                min={0}
                max={60}
                value={version}
                onChange={(e) => setVersion(Number(e.target.value))}
              />
            </label>
            <label>
              会话种子 {seed}
              <input
                type="range"
                min={1}
                max={999}
                value={seed}
                onChange={(e) => setSeed(Number(e.target.value))}
              />
            </label>
          </div>

          {block && (
            <>
              <div className="kpis">
                <div className="kpi">
                  <div className="k">与上一版的公共前缀</div>
                  <div className="v">
                    {block.commonPrefixWithPrevious} <small>tok</small>
                  </div>
                </div>
                <div className="kpi">
                  <div className="k">工具块总量</div>
                  <div className="v">
                    {block.totalTokens} <small>tok</small>
                  </div>
                </div>
                <div className="kpi">
                  <div className="k">冻结点</div>
                  <div className="v">
                    {block.frozenTokens} <small>tok</small>
                  </div>
                </div>
                <div className="kpi">
                  <div className="k">冻结点指纹</div>
                  <div className="v" style={{ fontSize: 14 }}>
                    {block.frozenDigest}
                  </div>
                </div>
              </div>

              <div className="segs">
                {block.segments.map((s, i) => (
                  <span
                    key={i}
                    className={
                      'seg' +
                      (s.kind === 'VERSION' ? ' version' : '') +
                      (s.kind === 'DEPRECATED' ? ' deprecated' : '')
                    }
                    title={`${s.key} · ${s.tokens} tok`}
                  >
                    {s.key} · {s.tokens}
                  </span>
                ))}
              </div>

              <p className="hint">
                保留率{' '}
                {((block.commonPrefixWithPrevious / Math.max(1, block.totalTokens)) * 100).toFixed(1)}
                % · 剩下的部分这一轮要按原价重算。
              </p>
            </>
          )}
        </section>
      )}

      <footer className="foot">
        数据现场计算 · 复现命令 mvn -o -pl toolver-core test -Dtest=ReportTest
      </footer>
    </div>
  )
}
