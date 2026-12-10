import { useEffect, useState } from 'react'
import { api, type BenchRow, type KeyRow, type Ledger, type State } from './api'

const ORDER = 'O-1001'

export default function App() {
  const [state, setState] = useState<State | null>(null)
  const [ledger, setLedger] = useState<Ledger | null>(null)
  const [outcome, setOutcome] = useState('')
  const [bench, setBench] = useState<BenchRow[]>([])
  const [keys, setKeys] = useState<KeyRow[]>([])
  const [busy, setBusy] = useState(false)

  const refresh = async () => setState(await api.state())

  const run = async (fn: () => Promise<void>) => {
    setBusy(true)
    try {
      await fn()
    } catch (e) {
      setOutcome(String(e))
    } finally {
      setBusy(false)
      await refresh()
    }
  }

  useEffect(() => {
    refresh()
    api.lifecycle().then(setBench)
    api.keys().then(setKeys)
  }, [])

  const createOrder = () =>
    run(async () => {
      setLedger(await api.createOrder(ORDER, '19.90'))
      setOutcome('建单完成,状态 CREATED')
    })

  const pay = () =>
    run(async () => {
      const r = await api.charge('k-' + ORDER, ORDER, '19.90')
      setLedger(r.ledger)
      setOutcome(`HTTP ${r.code} · ${r.note} · applied=${r.applied}\n${r.body}`)
    })

  const advance = (hours: number) =>
    run(async () => {
      const r = await api.advance(hours)
      setLedger(await api.ledger(ORDER))
      setOutcome(`时钟 +${hours}h,清扫结果: ${JSON.stringify(r)}`)
    })

  const cls = (n: number) => (n > 0 ? 'bad' : 'good')

  return (
    <div className="wrap">
      <h1>幂等键的生命周期</h1>
      <div className="sub">
        同一个键,在 24 小时内是"重放",超过 24 小时就是"又扣一笔"。下面这个面板可以手动把时钟推过去。
      </div>

      <div className="panel">
        <h2>当前策略</h2>
        <div className="chips">
          {state && (
            <>
              <span className="chip">{state.policy}</span>
              <span className="chip">热 {state.hotTtlHours}h</span>
              <span className="chip">冷 {state.archiveDays}d</span>
              <span className="chip">到期动作 {state.onExpiry}</span>
              <span className="chip">热表 {state.hotRows} 行</span>
              <span className="chip">冷表 {state.archiveRows} 行</span>
            </>
          )}
        </div>

        <div className="row">
          <button className="primary" onClick={createOrder} disabled={busy}>建单</button>
          <button className="primary" onClick={pay} disabled={busy}>支付(同键)</button>
          <button onClick={() => advance(1)} disabled={busy}>时钟 +1h</button>
          <button onClick={() => advance(25)} disabled={busy}>时钟 +25h(键过期)</button>
          <button className="warn" onClick={() => advance(91 * 24)} disabled={busy}>时钟 +91 天</button>
        </div>

        {ledger && (
          <div className="cards">
            <div className="card">
              <div className="k">订单状态</div>
              <div className="v">{ledger.status}</div>
            </div>
            <div className="card">
              <div className="k">账本笔数</div>
              <div className={'v ' + (ledger.chargeRows > 1 ? 'risk' : 'safe')}>{ledger.chargeRows}</div>
            </div>
            <div className="card">
              <div className="k">通知条数</div>
              <div className={'v ' + (ledger.notifyCount > 1 ? 'risk' : '')}>{ledger.notifyCount}</div>
            </div>
            <div className="card">
              <div className="k">实际扣款</div>
              <div className="v">{ledger.chargedAmount ?? '—'}</div>
            </div>
          </div>
        )}

        {outcome && <pre style={{ marginTop: 14 }}>{outcome}</pre>}
        <div className="note">
          试试这个顺序:建单 → 支付 → 「时钟 +25h」→ 再点一次「支付」。同一个键,第二次返回的是
          <code>durable:true</code> 的归档重放,钱不会多。把策略换成"硬删"再看,就是两笔。
        </div>
      </div>

      <div className="panel">
        <h2>保留策略 × 重试剧本(120 单 / 720 次调用)</h2>
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>配置</th><th>剧本</th><th>尝试</th><th>执行</th><th>重复单</th>
                <th>重复钱</th><th>漂移</th><th>中间态</th><th>热峰</th><th>冷表</th><th>p95/ms</th>
              </tr>
            </thead>
            <tbody>
              {bench.map((r) => (
                <tr key={r.config + r.scenario}>
                  <td>{r.config}</td>
                  <td>{r.scenario}</td>
                  <td>{r.attempts}</td>
                  <td>{r.executions}</td>
                  <td className={cls(r.duplicateOrders)}>{r.duplicateOrders}</td>
                  <td className={cls(r.duplicateMoney)}>{r.duplicateMoney}</td>
                  <td className={cls(r.drift)}>{r.drift}</td>
                  <td className={cls(r.stuck)}>{r.stuck}</td>
                  <td>{r.hotPeak}</td>
                  <td>{r.archiveRows}</td>
                  <td>{r.p95Ms.toFixed(2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="note">
          重复钱只在"钱出去了、单没改"的中间态上出现。中间态那一列在 L4/L5 里不为零,意思是:
          幂等键只管"不重复扣",不管"这单到底付没付成"。
        </div>
      </div>

      <div className="panel">
        <h2>键策略 × 失败模式(200 个意图 / 600 次调用)</h2>
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>键策略</th><th>多扣</th><th>重规划</th><th>重建单</th><th>误杀</th>
                <th>答错</th><th>正确拒</th><th>422</th><th>双通知</th>
              </tr>
            </thead>
            <tbody>
              {keys.map((r) => (
                <tr key={r.strategy}>
                  <td>{r.strategy}</td>
                  <td className={cls(r.overCharged)}>{r.overCharged}</td>
                  <td className={cls(r.dupFromReplan)}>{r.dupFromReplan}</td>
                  <td className={cls(r.dupFromRecreate)}>{r.dupFromRecreate}</td>
                  <td className={cls(r.falseReject)}>{r.falseReject}</td>
                  <td className={cls(r.wrongAmount)}>{r.wrongAmount}</td>
                  <td>{r.correctedRejected}</td>
                  <td>{r.blocked422}</td>
                  <td className={cls(r.doubleNotify)}>{r.doubleNotify}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="note">
          客户端 UUID 只在"客户端自己重建了意图"时失手;服务端建单派生在重规划重建单时也会;
          内容哈希一笔不多扣,但把真实复购杀掉了;Agent 步骤键在重规划时最脆。
        </div>
      </div>
    </div>
  )
}
