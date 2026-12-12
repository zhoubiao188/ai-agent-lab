export type Step = {
  turn: number
  query: string
  vague: boolean
  tools: string[]
  required: string[]
  requiredCovered: boolean
  toolTokens: number
  inputTokens: number
  cachedTokens: number
  cachePct: number
  changed: boolean
  costYuan: number
  ms: number
}

export type Trace = {
  sessionId: string
  topic: string
  config: string
  steps: Step[]
  totalCostYuan: number
  cachePct: number
  changes: number
}

export type Row = {
  config: string
  turns: number
  success: number
  successRate: number
  harmful: number
  absent: number
  retried: number
  recovered: number
  avgTools: number
  avgToolTokens: number
  avgInputTokens: number
  cacheHitPct: number
  costPer1k: number
  churnPer1k: number
  avgMs: number
  p95Ms: number
}

export type KRow = {
  k: number
  recall: number
  avgToolTokens: number
  successRate: number
  harmful: number
  costPer1k: number
  cacheHitPct: number
}

export type ChurnRow = {
  churnRate: number
  cacheHitPct: number
  avgUncachedTokens: number
  costPer1k: number
  avgMs: number
}

export type VagueRow = {
  vagueRate: number
  ragSuccess: number
  ragHarmful: number
  ragAbsent: number
  ragCost: number
  coreSuccess: number
  coreHarmful: number
  coreAbsent: number
  coreCost: number
}

async function j<T>(r: Response): Promise<T> {
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
  return (await r.json()) as T
}

export const api = {
  summary: () => fetch('/api/summary').then((r) => j<{ text: string; modes: string[] }>(r)),
  replay: (mode: string, k: number, session: number) =>
    fetch(`/api/replay?mode=${mode}&k=${k}&session=${session}`).then((r) => j<Trace>(r)),
  matrix: () => fetch('/api/bench/matrix').then((r) => j<Row[]>(r)),
  kSweep: () => fetch('/api/bench/k').then((r) => j<KRow[]>(r)),
  churn: () => fetch('/api/bench/churn').then((r) => j<ChurnRow[]>(r)),
  vague: () => fetch('/api/bench/vague').then((r) => j<VagueRow[]>(r))
}

export const MODE_LABEL: Record<string, string> = {
  FULL: 'T0 全量注入',
  RAG_SCORE: 'T1 top-K 分数序',
  RAG_STABLE: 'T2 top-K id 序',
  RAG_STABLE_RETRY: 'T3 + 缺失重试',
  CORE_STABLE: 'T4 核心 + top-K',
  CORE_STABLE_RETRY: 'T5 + 缺失重试',
  CORE_STICKY_RETRY: 'T6 + 会话粘性'
}

export const pct = (v: number, digits = 1) => `${(v * 100).toFixed(digits)}%`
export const num = (v: number) => v.toLocaleString('zh-CN')
export const yuan = (v: number) => `${v.toFixed(4)} 元`
