export type Item = {
  id: string
  kind: string
  tokens: number
  stable: boolean
  text: string
}

export type Tier = {
  code: string
  capability: number
  inputPrice: number
  outputPrice: number
  baseLatencyMs: number
  attentionWindow: number
}

export type Session = {
  taskId: string
  question: string
  rawTokens: number
  difficulty: number
  requiredEvidence: string[]
  needsMemory: boolean
  items: Item[]
  tiers: Tier[]
}

export type Kept = { id: string; kind: string; tokens: number; stable: boolean; text: string }
export type Dropped = { id: string; kind: string; tokens: number; reason: string }

export type Assemble = {
  rawTokens: number
  tokens: number
  savedTokens: number
  savedRatio: number
  prefixTokens: number
  prefixHash: string
  kept: Kept[]
  dropped: Dropped[]
  budget: number
  policy: string
  tier: string
  routedFrom: string
  routeScore: number
  routeReason: string
  cacheHit: boolean
  cacheHitRate: number
  cacheHits: number
  cacheMisses: number
  tokensByKind: Record<string, number>
  costYuan: number
  costPer1k: number
  fullCostPer1k: number
  cachedYuan: number
  latencyMs: number
  fullLatencyMs: number
  evidence: Record<string, string>
  needsMemory: boolean
  memoryKept: boolean
}

export type ContextRow = {
  config: string
  tasks: number
  success: number
  successRate: number
  missingEvidence: number
  memoryLost: number
  degraded: number
  lowCapability: number
  distracted: number
  avgInputTokens: number
  avgRawTokens: number
  tokenSavePct: number
  cacheHitPct: number
  costPer1k: number
  savedPer1k: number
  avgMs: number
  p95Ms: number
}

export type RouterRow = {
  strategy: string
  tasks: number
  success: number
  successRate: number
  misrouteUnder: number
  misrouteOver: number
  escalated: number
  escalateSuccess: number
  capFail: number
  distractFail: number
  evidenceLost: number
  avgCostPer1k: number
  costVsLarge: number
  avgMs: number
  p95Ms: number
}

export type CurveRow = {
  turn: number
  rawTokens: number
  budgetedTokens: number
  rawCost: number
  budgetedCost: number
  cumulativeRaw: number
  cumulativeBudgeted: number
  cacheHit: boolean
  droppedItems: number
}

async function j<T>(r: Response): Promise<T> {
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
  return (await r.json()) as T
}

export type AssembleReq = {
  budget: number
  policy: string
  useCache: boolean
  prefixNonce: boolean
  tier: string
  autoRoute: boolean
}

export const api = {
  session: () => fetch('/api/session').then((r) => j<Session>(r)),
  assemble: (req: AssembleReq) =>
    fetch('/api/assemble', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(req)
    }).then((r) => j<Assemble>(r)),
  resetCache: () => fetch('/api/cache/reset', { method: 'POST' }).then((r) => j<unknown>(r)),
  context: () => fetch('/api/bench/context').then((r) => j<ContextRow[]>(r)),
  router: () => fetch('/api/bench/router').then((r) => j<RouterRow[]>(r)),
  curve: () => fetch('/api/curve').then((r) => j<CurveRow[]>(r))
}

export const KIND_LABEL: Record<string, string> = {
  SYSTEM: '系统提示词',
  QUESTION: '当前问题',
  TOOL_SCHEMA: '工具 Schema',
  MEMORY: '记忆摘要',
  SUMMARY: '压缩摘要',
  RETRIEVAL: '检索片段',
  TURN: '历史轮次',
  SCRATCH: '工具原始返回'
}

export const KIND_COLOR: Record<string, string> = {
  SYSTEM: 'var(--k-system)',
  QUESTION: 'var(--k-question)',
  TOOL_SCHEMA: 'var(--k-tool)',
  MEMORY: 'var(--k-memory)',
  SUMMARY: 'var(--k-summary)',
  RETRIEVAL: 'var(--k-retrieval)',
  TURN: 'var(--k-turn)',
  SCRATCH: 'var(--k-scratch)'
}

export const REASON_LABEL: Record<string, string> = {
  BUDGET: '超总预算',
  KIND_CAP: '超分类上限',
  POLICY: '被策略挤出'
}

export const yuan = (v: number) => `${v.toFixed(4)} 元`
export const pct = (v: number) => `${(v * 100).toFixed(1)}%`
