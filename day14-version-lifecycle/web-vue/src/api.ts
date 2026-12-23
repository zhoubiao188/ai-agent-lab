export interface LifecycleRow {
  name: string
  migration: string
  turns: number
  hitPct: number
  costPer1k: number
  extraPer1k: number
  tokenYuanPerDay: number
  holdYuanPerDay: number
  totalYuanPerDay: number
  peakVersions: number
  avgVersions: number
  versionDays: number
  zombieDays: number
  migrations: number
  migrationsPer1k: number
  wastedMigrations: number
  coldStarts: number
  misReclaims: number
  warmupCalls: number
  contextKeptPct: number
}

export interface LeaseRow {
  leaseHours: number
  misReclaims: number
  peakVersions: number
  avgVersions: number
  medianDelayHours: number
  zombieDays: number
  contextKeptPct: number
  totalYuanPerDay: number
  hitPct: number
}

export interface SensitivityRow {
  holdYuanPerVersionDay: number
  best: string
  avgVersions: number
  tokenYuanPerDay: number
  totalYuanPerDay: number
}

export interface VersionView {
  version: number
  releasedHour: number
  peakPins: number
  migratedOut: number
  firstZeroHour: number | null
  lastActiveHour: number | null
  reclaimedHour: number | null
  lifeHours: number | null
}

export interface Timeline {
  key: string
  policy: string
  row: LifecycleRow
  versions: VersionView[]
}

export interface SimReq {
  idleTtlHours: number
  maxLifetimeHours: number
  migration: string
  lazy: boolean
  gc: boolean
  graceHours: number
  rollbackHours: number
  leaseHours: number
}

const BASE = '/api'

async function get<T>(path: string): Promise<T> {
  const res = await fetch(BASE + path)
  if (!res.ok) throw new Error(`${path} -> HTTP ${res.status}`)
  return (await res.json()) as T
}

export const api = {
  ladder: () => get<LifecycleRow[]>('/ladder'),
  migration: () => get<LifecycleRow[]>('/migration'),
  lease: () => get<LeaseRow[]>('/lease'),
  sensitivity: () => get<SensitivityRow[]>('/sensitivity'),
  timeline: (policy: string) => get<Timeline>(`/timeline?policy=${policy}`),
  simulate: async (req: SimReq): Promise<LifecycleRow> => {
    const res = await fetch(BASE + '/simulate', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(req)
    })
    if (!res.ok) throw new Error(`/simulate -> HTTP ${res.status}`)
    return (await res.json()) as LifecycleRow
  }
}
