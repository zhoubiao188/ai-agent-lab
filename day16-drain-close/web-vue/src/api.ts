export type Verdict = 'SAFE' | 'PREMATURE' | 'HUNG'

export interface CloseRow {
  code: string
  name: string
  adds: string
  miss: string
  premature: number
  safe: number
  hung: number
  meanSec: number
  p95Sec: number
  forms: string
}

export interface SealRow {
  code: string
  label: string
  grace: string
  total: number
  notDrained: number
  notDrainedPct: number
  meanDays: number
  p95Days: number
  meanNewCalls: number
}

export interface QuietRow {
  code: string
  label: string
  window: string
  windowSec: number
  premature: number
  prematurePct: number
  meanSec: number
  p95Sec: number
}

export interface TombRow {
  code: string
  label: string
  retentionDays: number
  total: number
  caught: number
  lost: number
  caughtPct: number
  affectedVersions: number
  affectedPct: number
  cbCaught: number
  cbTotal: number
  retryCaught: number
  retryTotal: number
  auditCaught: number
  auditTotal: number
}

export interface ShapeInfo {
  id: string
  code: string
  label: string
  weight: number
  desc: string
}

export interface RuleInfo {
  id: string
  code: string
  label: string
  adds: string
  misses: string
}

export interface ReplayResult {
  shape: string
  shapeLabel: string
  rule: string
  ruleLabel: string
  verdict: Verdict
  verdictLabel: string
  closeSec: number
  closeText: string
  missedAt: number
  missedText: string
  missedForm: string
  trace: string[]
}

export const VERDICT_LABEL: Record<Verdict, string> = {
  SAFE: '安全关闭',
  PREMATURE: '误关',
  HUNG: '超期挂死'
}

export function fmtSec(s: number): string {
  if (s < 60) return Math.round(s) + 's'
  if (s < 3600) return (s / 60).toFixed(1) + 'min'
  if (s < 86400) return (s / 3600).toFixed(1) + 'h'
  return (s / 86400).toFixed(1) + 'd'
}

const BASE = '/api'

async function get<T>(path: string): Promise<T> {
  const res = await fetch(BASE + path)
  if (!res.ok) throw new Error(`${path} -> HTTP ${res.status}`)
  return (await res.json()) as T
}

export const api = {
  close: () => get<CloseRow[]>('/close'),
  seal: () => get<SealRow[]>('/seal'),
  quiet: () => get<QuietRow[]>('/quiet'),
  tombstone: () => get<TombRow[]>('/tombstone'),
  shapes: () => get<ShapeInfo[]>('/shapes'),
  rules: () => get<RuleInfo[]>('/rules'),
  replay: async (shape: string, rule: string, attempt: number): Promise<ReplayResult> => {
    const res = await fetch(BASE + '/replay', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ shape, rule, attempt })
    })
    if (!res.ok) throw new Error(`/replay -> HTTP ${res.status}`)
    return (await res.json()) as ReplayResult
  }
}
