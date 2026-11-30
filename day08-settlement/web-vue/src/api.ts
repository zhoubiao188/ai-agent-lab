export type StepStatus = 'SUCCEEDED' | 'FAILED' | 'UNCERTAIN' | 'SKIPPED'

export interface StepView {
  stepId: string
  tool: string
  status: StepStatus
  attempts: number
  elapsedMillis: number
  message: string
}

export interface EventView {
  seq: number
  stepId: string
  type: string
  tool: string
  note: string
}

export interface RunView {
  sagaId: string
  orderId: string
  amount: string
  config: string
  state: string
  reason: string
  forward: StepView[]
  compensations: StepView[]
  manual: string[]
  orderStatus: string
  netAmount: string
  calls: number
  events: EventView[]
}

export interface DiffView {
  type: string
  label: string
  sagaId: string
  stepId: string
  internal: string
  external: string
  detail: string
  autoHealable: boolean
}

export interface ReconcileView {
  items: DiffView[]
  gap: string
  internalTotal: string
  externalTotal: string
  healable: number
  manual: number
  counts: Record<string, number>
}

export interface BenchRow {
  configId: string
  label: string
  sagas: number
  completed: number
  fundDiff: number
  netGap: string
  moneyWrong: number
  stuck: number
  manual: number
  calls: number
  diffs: Record<string, number>
}

export interface BenchView {
  sagas: number
  results: BenchRow[]
  table: string
}

export async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(path, {
    headers: { 'Content-Type': 'application/json' },
    ...init
  })
  if (!res.ok) {
    throw new Error(`${res.status} ${res.statusText}`)
  }
  return res.json() as Promise<T>
}

export const post = <T>(path: string, body?: unknown) =>
  api<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) })
