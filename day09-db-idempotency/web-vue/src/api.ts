export interface OutcomeView {
  thread: number
  code: number
  replayed: boolean
  body: string
}

export interface RaceResponse {
  mode: string
  scenario: string
  threads: number
  outcomes: OutcomeView[]
  ledgerRows: number
  notifyRows: number
  finalStatus: string
  corrupted: number
  elapsedMillis: number
}

export interface BenchRow {
  mode: string
  scenario: string
  orders: number
  attempts: number
  accepted: number
  rejected: number
  errors: number
  corrupted: number
  ledgerPerOrder: number
  notifyPerOrder: number
  elapsedMillis: number
}

async function get<T>(url: string): Promise<T> {
  const r = await fetch(url)
  if (!r.ok) throw new Error(`${url} → ${r.status}`)
  return r.json() as Promise<T>
}

export function runRace(mode: string, scenario: string, threads: number) {
  return fetch('/api/race', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ mode, scenario, threads })
  }).then(async (r) => {
    if (!r.ok) throw new Error(`race → ${r.status}`)
    return (await r.json()) as RaceResponse
  })
}

export function loadBench() {
  return get<BenchRow[]>('/api/bench')
}

export function resultOf(body: string): string {
  try {
    return JSON.parse(body).result ?? JSON.parse(body).error ?? '-'
  } catch {
    return '-'
  }
}
