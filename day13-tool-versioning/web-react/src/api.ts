export interface RolloutRow {
  name: string
  layout: string
  pin: boolean
  batchDays: number
  releases: number
  turns: number
  hitPct: number
  deployHitPct: number
  costPer1k: number
  rebuildYuanPerRelease: number
  pinErr: number
  pinErrPer1k: number
  maxVersions: number
  toolTokensPerTurn: number
  avgMs: number
  p95Ms: number
}

export interface RetentionRow {
  type: string
  count: number
  l0: number
  l1: number
  l2: number
  l3: number
}

export interface WindowRow {
  batchDays: number
  pin: boolean
  releases: number
  hitPct: number
  costPer1k: number
  deployHitPct: number
  avgWaitDays: number
  deferred: number
}

export interface GrayRow {
  grayPct: number
  pin: boolean
  hitPct: number
  costPer1k: number
  pinErr: number
  maxVersions: number
}

export interface SegView {
  key: string
  tokens: number
  kind: 'VERSION' | 'TOOL' | 'DEPRECATED'
}

export interface BlockView {
  version: number
  layout: string
  tombstone: boolean
  totalTokens: number
  frozenTokens: number
  frozenDigest: string
  segments: SegView[]
  commonPrefixWithPrevious: number
}

const BASE = '/api'

async function get<T>(path: string): Promise<T> {
  const res = await fetch(BASE + path)
  if (!res.ok) throw new Error(`${path} -> HTTP ${res.status}`)
  return (await res.json()) as T
}

export const api = {
  rollout: () => get<RolloutRow[]>('/rollout'),
  retention: () => get<RetentionRow[]>('/retention'),
  window: () => get<WindowRow[]>('/window'),
  gray: () => get<GrayRow[]>('/gray'),
  block: (version: number, layout: string, tombstone: boolean, seed: number) =>
    get<BlockView>(`/block?version=${version}&layout=${layout}&tombstone=${tombstone}&seed=${seed}`),
  health: () => get<{ ok: boolean; versions: number }>('/health')
}
