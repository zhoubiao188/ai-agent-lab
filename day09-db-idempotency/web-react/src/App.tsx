import { useEffect, useState } from 'react'
import { loadBench, runRace, type BenchRow, type RaceResponse } from './api'
import RacePanel from './components/RacePanel'
import BenchTable from './components/BenchTable'

const MODES = [
  { value: 'A0_NAIVE', label: 'A0 裸执行' },
  { value: 'A1_MEMORY', label: 'A1 内存判重' },
  { value: 'A2_UNIQUE_INDEX', label: 'A2 唯一索引' },
  { value: 'A3_UNIQUE_RESULT', label: 'A3 唯一索引+结果' },
  { value: 'A4_FULL', label: 'A4 全量防线' }
]

const SCENARIOS = [
  { value: 'S1', label: 'S1 同键重复(12 个同一幂等键)' },
  { value: 'S2', label: 'S2 异键同意图(12 个不同键)' },
  { value: 'S3', label: 'S3 已取消订单(12 个去付一张废单)' }
]

export default function App() {
  const [mode, setMode] = useState('A0_NAIVE')
  const [scenario, setScenario] = useState('S1')
  const [threads, setThreads] = useState(12)

  const [result, setResult] = useState<RaceResponse | null>(null)
  const [running, setRunning] = useState(false)
  const [error, setError] = useState('')

  const [benchRows, setBenchRows] = useState<BenchRow[]>([])
  const [benchLoading, setBenchLoading] = useState(false)

  async function fire() {
    setRunning(true)
    setError('')
    try {
      setResult(await runRace(mode, scenario, threads))
    } catch (e) {
      setError(String(e))
    } finally {
      setRunning(false)
    }
  }

  async function fetchBench() {
    setBenchLoading(true)
    setError('')
    try {
      setBenchRows(await loadBench())
    } catch (e) {
      setError(String(e))
    } finally {
      setBenchLoading(false)
    }
  }

  useEffect(() => {
    void fire()
    // 首屏跑一次默认配置
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  return (
    <div className="wrap">
      <header>
        <h1>Day 09 · 幂等不在 if 里,在唯一索引和 WHERE 条件里</h1>
        <p>
          12 个请求同时打进来。选一个配置,看数据库最后变成了什么样:
          钱扣了几次、通知发了几条、订单状态对不对。
        </p>
      </header>

      <div className="card">
        <h2>1、选配置和剧本</h2>
        <div className="grid">
          <label className="field">
            幂等配置
            <select value={mode} onChange={(e) => setMode(e.target.value)}>
              {MODES.map((m) => (
                <option key={m.value} value={m.value}>
                  {m.label}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            并发剧本
            <select value={scenario} onChange={(e) => setScenario(e.target.value)}>
              {SCENARIOS.map((s) => (
                <option key={s.value} value={s.value}>
                  {s.label}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            并发线程数
            <input
              type="number"
              min={2}
              max={48}
              value={threads}
              onChange={(e) => setThreads(Number(e.target.value))}
            />
          </label>
          <label className="field">
            &nbsp;
            <button disabled={running} onClick={fire}>
              {running ? '正在并发…' : '同时打进去'}
            </button>
          </label>
        </div>
        {error && <p className="err">{error}</p>}
      </div>

      {result && (
        <div className="card">
          <h2>2、数据库最后的样子</h2>
          <div className="stats">
            <div className={result.ledgerRows > 1 ? 'stat bad' : 'stat good'}>
              <div className="k">账本行数</div>
              <div className="v">{result.ledgerRows}</div>
            </div>
            <div className={result.notifyRows > 1 ? 'stat bad' : 'stat good'}>
              <div className="k">通知条数</div>
              <div className="v">{result.notifyRows}</div>
            </div>
            <div className={result.finalStatus === 'PAID' ? 'stat good' : 'stat warn'}>
              <div className="k">订单最终状态</div>
              <div className="v" style={{ fontSize: 16 }}>
                {result.finalStatus}
              </div>
            </div>
            <div className={result.corrupted > 0 ? 'stat bad' : 'stat good'}>
              <div className="k">状态错乱</div>
              <div className="v">{result.corrupted}</div>
            </div>
            <div className="stat">
              <div className="k">耗时</div>
              <div className="v">
                {result.elapsedMillis}
                <span style={{ fontSize: 12 }}> ms</span>
              </div>
            </div>
          </div>

          <h2 style={{ marginTop: 18 }}>3、每个请求看到了什么</h2>
          <RacePanel outcomes={result.outcomes} />
        </div>
      )}

      <div className="card">
        <h2>4、15 组评测(60 单 × 12 线程)</h2>
        <div className="grid" style={{ marginBottom: 12 }}>
          <label className="field">
            &nbsp;
            <button disabled={benchLoading} onClick={fetchBench}>
              {benchLoading ? '跑着…' : '跑一遍全表'}
            </button>
          </label>
        </div>
        <BenchTable rows={benchRows} loading={benchLoading} />
      </div>
    </div>
  )
}
