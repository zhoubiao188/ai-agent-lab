import { useEffect, useMemo, useState } from 'react'
import {
  api,
  type LeaseRow,
  type LifecycleRow,
  type SensitivityRow,
  type SimReq,
  type Timeline
} from './api'

type Tab = 'ladder' | 'migration' | 'lease' | 'timeline' | 'sim'

function pct(v: number): string {
  return v.toFixed(1) + '%'
}

function hourToDay(h: number | null): string {
  if (h === null) return '—'
  return `D${Math.floor(h / 24)} + ${h % 24}h`
}

const DEFAULT_FORM: SimReq = {
  idleTtlHours: 168,
  maxLifetimeHours: 168,
  migration: 'CHECKPOINT',
  lazy: true,
  gc: true,
  graceHours: 24,
  rollbackHours: 24,
  leaseHours: 0
}

export default function App() {
  const [tab, setTab] = useState<Tab>('ladder')
  const [err, setErr] = useState('')
  const [ladder, setLadder] = useState<LifecycleRow[]>([])
  const [migration, setMigration] = useState<LifecycleRow[]>([])
  const [lease, setLease] = useState<LeaseRow[]>([])
  const [sensitivity, setSensitivity] = useState<SensitivityRow[]>([])

  const [policy, setPolicy] = useState('P3')
  const [timeline, setTimeline] = useState<Timeline | null>(null)
  const [picked, setPicked] = useState<number | null>(null)

  const [form, setForm] = useState<SimReq>(DEFAULT_FORM)
  const [simResult, setSimResult] = useState<LifecycleRow | null>(null)
  const [simBusy, setSimBusy] = useState(false)

  useEffect(() => {
    Promise.all([api.ladder(), api.migration(), api.lease(), api.sensitivity()])
      .then(([l, m, le, s]) => {
        setLadder(l)
        setMigration(m)
        setLease(le)
        setSensitivity(s)
      })
      .catch((e) => setErr(String(e)))
  }, [])

  useEffect(() => {
    api
      .timeline(policy)
      .then((t) => {
        setTimeline(t)
        setPicked(null)
      })
      .catch((e) => setErr(String(e)))
  }, [policy])

  const maxTotal = useMemo(() => Math.max(1, ...ladder.map((r) => r.totalYuanPerDay)), [ladder])
  const minTotal = useMemo(
    () => Math.min(...ladder.map((r) => r.totalYuanPerDay)),
    [ladder]
  )
  const pickedView = useMemo(
    () => timeline?.versions.find((v) => v.version === picked) ?? null,
    [timeline, picked]
  )

  async function runSim() {
    setSimBusy(true)
    setErr('')
    try {
      setSimResult(await api.simulate(form))
    } catch (e) {
      setErr(String(e))
    } finally {
      setSimBusy(false)
    }
  }

  return (
    <div className="app">
      <header className="top">
        <div>
          <h1>工具版本的生命周期</h1>
          <p className="sub">钉住的版本,什么时候可以回收 · Day 14 · Spring Cloud 网关租约 + 410 迁移</p>
        </div>
        <div className="badge">
          <span className="dot" /> 90 天 · 6,000 会话槽位 · 每天 1 万轮
        </div>
      </header>

      <nav className="tabs">
        <button className={tab === 'ladder' ? 'on' : ''} onClick={() => setTab('ladder')}>寿命阶梯</button>
        <button className={tab === 'migration' ? 'on' : ''} onClick={() => setTab('migration')}>迁移方式</button>
        <button className={tab === 'lease' ? 'on' : ''} onClick={() => setTab('lease')}>租约扫描</button>
        <button className={tab === 'timeline' ? 'on' : ''} onClick={() => setTab('timeline')}>版本台账</button>
        <button className={tab === 'sim' ? 'on' : ''} onClick={() => setTab('sim')}>调参</button>
      </nav>

      {err && <p className="err">{err}</p>}

      {tab === 'ladder' && (
        <section className="panel">
          <h2>寿命阶梯:靠什么把版本送走</h2>
          <p className="hint">
            所有行都开着 7 天空闲过期 + 回收(宽限 24h、回滚窗口 24h)。P0 不设最长寿命;P1~P5 只改最长寿命;P6~P8 只用空闲过期。
            合计/天 = token 账单 + 6 元/版本·天 × 平均并存版本。
          </p>
          <table>
            <thead>
              <tr>
                <th>策略</th>
                <th>命中</th>
                <th>元/千轮</th>
                <th>其中迁移</th>
                <th>迁移/千</th>
                <th>截断</th>
                <th>峰值版</th>
                <th>版本·天</th>
                <th>僵尸·天</th>
                <th>持有/天</th>
                <th>token/天</th>
                <th style={{ width: 130 }}>合计/天</th>
              </tr>
            </thead>
            <tbody>
              {ladder.map((r) => (
                <tr key={r.name} className={r.totalYuanPerDay === minTotal ? 'sel' : ''}>
                  <td>{r.name}</td>
                  <td className="num">{pct(r.hitPct)}</td>
                  <td className="num">{r.costPer1k.toFixed(2)}</td>
                  <td className="num">{r.extraPer1k.toFixed(2)}</td>
                  <td className="num">{r.migrationsPer1k.toFixed(1)}</td>
                  <td className="num">
                    {r.coldStarts > 1000 ? <span className="tag bad">{r.coldStarts}</span> : r.coldStarts}
                  </td>
                  <td className="num">{r.peakVersions}</td>
                  <td className="num">{r.versionDays.toFixed(0)}</td>
                  <td className="num">{r.zombieDays.toFixed(0)}</td>
                  <td className="num">{r.holdYuanPerDay.toFixed(0)}</td>
                  <td className="num">{r.tokenYuanPerDay.toFixed(0)}</td>
                  <td>
                    <div className="total-cell">
                      <div className={r.totalYuanPerDay === maxTotal ? 'bar warn' : 'bar'}>
                        <i style={{ width: `${(r.totalYuanPerDay / maxTotal) * 100}%` }} />
                      </div>
                      <span className="num">{r.totalYuanPerDay.toFixed(0)}</span>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>

          <h3 style={{ margin: '22px 0 6px', fontSize: 14 }}>
            最优点由持有成本决定:一个热版本一天养它多少钱
          </h3>
          <table>
            <thead>
              <tr>
                <th>持有元/版本·天</th>
                <th>最该选的寿命</th>
                <th>平均并存版本</th>
                <th>token 元/天</th>
                <th>合计元/天</th>
              </tr>
            </thead>
            <tbody>
              {sensitivity.map((s) => (
                <tr key={s.holdYuanPerVersionDay}>
                  <td className="num">{s.holdYuanPerVersionDay.toFixed(0)}</td>
                  <td>{s.best}</td>
                  <td className="num">{s.avgVersions.toFixed(1)}</td>
                  <td className="num">{s.tokenYuanPerDay.toFixed(0)}</td>
                  <td className="num">{s.totalYuanPerDay.toFixed(0)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}

      {tab === 'migration' && (
        <section className="panel">
          <h2>迁移方式:被赶走的会话怎么搬家</h2>
          <p className="hint">
            最长寿命固定 3 天、空闲过期 7 天。惰性 = 到期只打标记,下一个回合才搬;立即 = 到期就在后台搬并预热一次。
          </p>
          <table>
            <thead>
              <tr>
                <th>方式</th>
                <th>迁移/千轮</th>
                <th>白迁</th>
                <th>迁移元/千轮</th>
                <th>上下文保留</th>
                <th>截断</th>
                <th>峰值版</th>
                <th>token/天</th>
                <th>持有/天</th>
                <th>合计/天</th>
              </tr>
            </thead>
            <tbody>
              {migration.map((r) => (
                <tr key={r.name}>
                  <td>{r.name}</td>
                  <td className="num">{r.migrationsPer1k.toFixed(1)}</td>
                  <td className="num">
                    {r.wastedMigrations > 0 ? <span className="tag bad">{r.wastedMigrations}</span> : 0}
                  </td>
                  <td className="num">{r.extraPer1k.toFixed(2)}</td>
                  <td className="num">{pct(r.contextKeptPct)}</td>
                  <td className="num">{r.coldStarts}</td>
                  <td className="num">{r.peakVersions}</td>
                  <td className="num">{r.tokenYuanPerDay.toFixed(0)}</td>
                  <td className="num">{r.holdYuanPerDay.toFixed(0)}</td>
                  <td className="num"><b>{r.totalYuanPerDay.toFixed(0)}</b></td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint" style={{ marginTop: 12 }}>
            硬切:新版本上开空会话,历史清零。检查点:把旧历史压成 800 token 摘要带进新版本,多一次摘要调用。
            白迁 = 迁移对象在迁移之后再没有任何回合 —— 立即迁移独有的浪费。
          </p>
        </section>
      )}

      {tab === 'lease' && (
        <section className="panel">
          <h2>租约扫描:GC 看不到会话,只能看租约</h2>
          <p className="hint">
            基线:空闲过期 7d + 最长寿命 3d + 检查点·惰性,只换租约时长。误回收 = 会话还在,版本却被 GC 收了,回来时吃一个 410。
          </p>
          <table>
            <thead>
              <tr>
                <th>租约</th>
                <th>误回收</th>
                <th>峰值版</th>
                <th>平均版</th>
                <th>回收延迟</th>
                <th>僵尸·天</th>
                <th>上下文保留</th>
                <th>合计/天</th>
                <th>命中</th>
              </tr>
            </thead>
            <tbody>
              {lease.map((r) => (
                <tr key={r.leaseHours} className={r.misReclaims === 0 && r.leaseHours <= 48 ? 'sel' : ''}>
                  <td>{r.leaseHours}h</td>
                  <td className="num">
                    {r.misReclaims > 0 ? <span className="tag bad">{r.misReclaims}</span> : <span className="tag on">0</span>}
                  </td>
                  <td className="num">{r.peakVersions}</td>
                  <td className="num">{r.avgVersions.toFixed(1)}</td>
                  <td className="num">{r.medianDelayHours.toFixed(1)}h</td>
                  <td className="num">{r.zombieDays.toFixed(0)}</td>
                  <td className="num">{pct(r.contextKeptPct)}</td>
                  <td className="num">{r.totalYuanPerDay.toFixed(0)}</td>
                  <td className="num">{pct(r.hitPct)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="hint" style={{ marginTop: 12 }}>
            回收延迟 = 版本最后一次有有效 pin 到被回收,永远是宽限期 24h + 1。租约只决定 activePins 什么时候归零。
          </p>
        </section>
      )}

      {tab === 'timeline' && (
        <section className="panel">
          <h2>版本台账:一个版本从发布到回收的一生</h2>
          <p className="hint">点一个方块看细节。绿色 = 测量窗结束时还活着,灰色 = 已被回收。</p>
          <div className="controls">
            <label>
              策略
              <select value={policy} onChange={(e) => setPolicy(e.target.value)}>
                <option value="P0">P0 只靠空闲过期(不设最长寿命)</option>
                <option value="P3">P3 最长寿命 7d</option>
                <option value="P4">P4 最长寿命 3d</option>
                <option value="P5">P5 最长寿命 1d</option>
              </select>
            </label>
            {timeline && <span className="tag on">峰值 {timeline.row.peakVersions} 个版本</span>}
            {timeline && <span className="tag">平均 {timeline.row.avgVersions.toFixed(1)}</span>}
            {timeline && <span className="tag bad">僵尸 {timeline.row.zombieDays.toFixed(0)} 版本·天</span>}
            {timeline && <span className="tag">迁移 {timeline.row.migrationsPer1k.toFixed(1)}/千轮</span>}
          </div>
          {timeline && (
            <div className="life-grid">
              {timeline.versions.map((v) => (
                <button
                  key={v.version}
                  className={
                    'life-cell ' +
                    (v.reclaimedHour === null ? 'alive' : 'dead') +
                    (picked === v.version ? ' picked' : '')
                  }
                  title={`v${v.version} · 峰值 pin ${v.peakPins} · ${
                    v.reclaimedHour === null ? '仍存活' : '活了 ' + v.lifeHours + 'h'
                  }`}
                  onClick={() => setPicked(v.version)}
                >
                  {v.version}
                </button>
              ))}
            </div>
          )}
          {pickedView && (
            <div className="kpis" style={{ marginTop: 16 }}>
              <div className="kpi">
                <div className="k">版本</div>
                <div className="v">
                  v{pickedView.version} <small>发布 {hourToDay(pickedView.releasedHour)}</small>
                </div>
              </div>
              <div className="kpi">
                <div className="k">峰值有效 pin</div>
                <div className="v">{pickedView.peakPins} <small>个会话</small></div>
              </div>
              <div className="kpi">
                <div className="k">从它迁出</div>
                <div className="v">{pickedView.migratedOut} <small>次</small></div>
              </div>
              <div className="kpi">
                <div className="k">寿命</div>
                <div className="v">
                  {pickedView.lifeHours === null ? '仍存活' : pickedView.lifeHours + 'h'}
                  <small> {pickedView.reclaimedHour === null ? '' : hourToDay(pickedView.reclaimedHour)}</small>
                </div>
              </div>
            </div>
          )}
        </section>
      )}

      {tab === 'sim' && (
        <section className="panel">
          <h2>调参:自己定一个生命周期策略</h2>
          <p className="hint">每次点击都会现场回放 90 天(约 1~2 秒)。</p>
          <div className="controls">
            <label>
              空闲过期 TTL
              <select value={form.idleTtlHours} onChange={(e) => setForm({ ...form, idleTtlHours: +e.target.value })}>
                <option value={0}>不过期</option>
                <option value={12}>12h</option>
                <option value={24}>24h</option>
                <option value={72}>3d</option>
                <option value={168}>7d</option>
                <option value={336}>14d</option>
              </select>
            </label>
            <label>
              最长寿命
              <select value={form.maxLifetimeHours} onChange={(e) => setForm({ ...form, maxLifetimeHours: +e.target.value })}>
                <option value={0}>不设上限</option>
                <option value={24}>1d</option>
                <option value={72}>3d</option>
                <option value={168}>7d</option>
                <option value={336}>14d</option>
                <option value={720}>30d</option>
              </select>
            </label>
            <label>
              迁移
              <select value={form.migration} onChange={(e) => setForm({ ...form, migration: e.target.value })}>
                <option value="CHECKPOINT">检查点</option>
                <option value="HARD">硬切</option>
              </select>
            </label>
            <label>
              <input type="checkbox" checked={form.lazy} onChange={(e) => setForm({ ...form, lazy: e.target.checked })} /> 惰性迁移
            </label>
            <label>
              <input type="checkbox" checked={form.gc} onChange={(e) => setForm({ ...form, gc: e.target.checked })} /> 开启回收
            </label>
            <label>
              租约
              <select value={form.leaseHours} onChange={(e) => setForm({ ...form, leaseHours: +e.target.value })}>
                <option value={0}>不过期</option>
                <option value={6}>6h</option>
                <option value={24}>24h</option>
                <option value={72}>72h</option>
                <option value={168}>7d</option>
              </select>
            </label>
            <label>
              宽限
              <select value={form.graceHours} onChange={(e) => setForm({ ...form, graceHours: +e.target.value })}>
                <option value={0}>0h</option>
                <option value={24}>24h</option>
                <option value={72}>72h</option>
              </select>
            </label>
            <label>
              回滚窗口
              <select value={form.rollbackHours} onChange={(e) => setForm({ ...form, rollbackHours: +e.target.value })}>
                <option value={0}>0h</option>
                <option value={24}>24h</option>
                <option value={72}>72h</option>
              </select>
            </label>
            <button className="run" disabled={simBusy} onClick={runSim}>
              {simBusy ? '跑……' : '跑一遍'}
            </button>
          </div>

          {simResult && (
            <>
              <div className="kpis" style={{ gridTemplateColumns: 'repeat(6, minmax(0, 1fr))' }}>
                <div className="kpi"><div className="k">合计元/天</div><div className="v">{simResult.totalYuanPerDay.toFixed(0)}</div></div>
                <div className="kpi"><div className="k">token 元/千轮</div><div className="v">{simResult.costPer1k.toFixed(2)}</div></div>
                <div className="kpi"><div className="k">命中</div><div className="v">{simResult.hitPct.toFixed(1)}%</div></div>
                <div className="kpi"><div className="k">峰值版本</div><div className="v">{simResult.peakVersions}</div></div>
                <div className="kpi"><div className="k">迁移/千轮</div><div className="v">{simResult.migrationsPer1k.toFixed(1)}</div></div>
                <div className="kpi"><div className="k">僵尸·天</div><div className="v">{simResult.zombieDays.toFixed(0)}</div></div>
              </div>
              <p className="hint" style={{ marginTop: 12 }}>
                截断 {simResult.coldStarts} 次 · 误回收 {simResult.misReclaims} 次 · 白迁 {simResult.wastedMigrations} 次 ·
                上下文保留 {simResult.contextKeptPct.toFixed(1)}% · 持有 {simResult.holdYuanPerDay.toFixed(0)} 元/天
              </p>
            </>
          )}
        </section>
      )}

      <footer className="foot">
        Day 14 · 版本生命周期 · 6,000 会话槽位 / 每天 10,000 轮 / 输入 12 元每百万 token、命中按 1/10 计
      </footer>
    </div>
  )
}
