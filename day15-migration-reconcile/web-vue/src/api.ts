export type Outcome =
  | 'OK'
  | 'DUPLICATE'
  | 'WRONG_AMOUNT'
  | 'SILENT_LOSS'
  | 'WRONG_EFFECT'
  | 'STUCK'
  | 'MANUAL'

export interface MatrixRow {
  code: string
  label: string
  cells: Outcome[]
  ok: number
  dup: number
  wrong: number
  loss: number
  stuck: number
  manual: number
  total: number
  okPct: number
}

export interface QueryRow {
  code: string
  label: string
  shape: string
  rates: number[]
  bad: number[][]
}

export interface DrainRow {
  window: string
  total: number
  fallback: number
  fallbackPct: number
  p50Sec: number
  p95Sec: number
  maxSec: number
}

export interface DriftRow {
  drift: string
  change: string
  detectable: boolean
  none: Outcome
  adapter: Outcome
  drain: Outcome
  n: number
}

export interface ScenarioInfo {
  id: string
  label: string
  drift: string
  applied: boolean
  recordPresent: boolean
  tool: string
  amountCents: number
  resumes: number
  idemCapable: boolean
}

export interface StrategyInfo {
  id: string
  code: string
  label: string
  desc: string
}

export interface PolicyInfo {
  id: string
  code: string
  label: string
  shape: string
}

export interface EventResult {
  scenario: string
  strategy: string
  outcome: Outcome
  charges: number
  totalCents: number
  trace: string[]
}

export const OUTCOME_LABEL: Record<Outcome, string> = {
  OK: '正确',
  DUPLICATE: '重复扣款',
  WRONG_AMOUNT: '金额错',
  SILENT_LOSS: '静默丢单',
  WRONG_EFFECT: '语义错',
  STUCK: '卡住',
  MANUAL: '转人工'
}

export const SCENARIO_LABEL: Record<string, string> = {
  S1: '已扣未确认',
  S2: '已发未决·已生效',
  S3: '已发未决·未生效',
  S4: '已成·台账丢失',
  S5: '单位漂移·未生效',
  S6: '工具下线·未生效',
  S7: '下线工具·移交重投×2'
}

const BASE = '/api'

async function get<T>(path: string): Promise<T> {
  const res = await fetch(BASE + path)
  if (!res.ok) throw new Error(`${path} -> HTTP ${res.status}`)
  return (await res.json()) as T
}

export const api = {
  matrix: () => get<MatrixRow[]>('/matrix'),
  queryTimeout: () => get<QueryRow[]>('/query-timeout'),
  drain: () => get<DrainRow[]>('/drain'),
  drift: () => get<DriftRow[]>('/drift'),
  scenarios: () => get<ScenarioInfo[]>('/scenarios'),
  strategies: () => get<StrategyInfo[]>('/strategies'),
  policies: () => get<PolicyInfo[]>('/policies'),
  replay: async (scenario: string, strategy: string, timeoutRate = 0, policy = 'P4_RETRY_SAME_KEY'): Promise<EventResult> => {
    const res = await fetch(BASE + '/replay', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ scenario, strategy, timeoutRate, policy })
    })
    if (!res.ok) throw new Error(`/replay -> HTTP ${res.status}`)
    return (await res.json()) as EventResult
  }
}
