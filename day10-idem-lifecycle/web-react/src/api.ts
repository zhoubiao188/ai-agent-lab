export type Ledger = {
  orderId: string
  status: string
  chargeRows: number
  chargedAmount: number | null
  notifyCount: number
}

export type Outcome = {
  code: number
  body: string
  applied: boolean
  note: string
  ledger: Ledger
}

export type State = {
  policy: string
  hotTtlHours: number
  archiveDays: number
  onExpiry: string
  hotRows: number
  archiveRows: number
  now: number
}

export type BenchRow = {
  config: string
  scenario: string
  orders: number
  attempts: number
  executions: number
  duplicateOrders: number
  duplicateMoney: number
  doubleNotify: number
  drift: number
  replayed: number
  stuck: number
  hotPeak: number
  archiveRows: number
  avgMs: number
  p95Ms: number
}

export type KeyRow = {
  strategy: string
  intents: number
  attempts: number
  overCharged: number
  dupFromReplan: number
  dupFromRecreate: number
  falseReject: number
  wrongAmount: number
  correctedRejected: number
  blocked422: number
  doubleNotify: number
  ok: number
}

async function j<T>(r: Response): Promise<T> {
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
  return (await r.json()) as T
}

export const api = {
  state: () => fetch('/api/state').then((r) => j<State>(r)),
  ledger: (orderId: string) =>
    fetch(`/api/ledger?orderId=${encodeURIComponent(orderId)}`).then((r) => j<Ledger>(r)),
  createOrder: (orderId: string, amount: string) =>
    fetch('/api/orders', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ orderId, sku: 'SKU-1', amount })
    }).then((r) => j<Ledger>(r)),
  charge: (idemKey: string, orderId: string, amount: string) =>
    fetch('/api/charge', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ idemKey, orderId, sku: 'SKU-1', amount })
    }).then((r) => j<Outcome>(r)),
  advance: (hours: number) =>
    fetch(`/api/advance?hours=${hours}`, { method: 'POST' }).then((r) => j<Record<string, number>>(r)),
  lifecycle: () => fetch('/api/bench/lifecycle').then((r) => j<BenchRow[]>(r)),
  keys: () => fetch('/api/bench/keys').then((r) => j<KeyRow[]>(r))
}
