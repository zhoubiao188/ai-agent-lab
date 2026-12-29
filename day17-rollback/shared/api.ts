export interface Row {
  id: string
  description: string
  action: string
  deadline: number
  finishAt: number
  reason: string
}

export interface Report {
  minute: number
  stage: string
  eligible: number
  rows: Row[]
}

export interface Replay {
  first: string
  switched: boolean
  dispatched: boolean
  state: { epoch: number, version: string, effect: string }
}

async function get<T>(path: string, signal: AbortSignal): Promise<T> {
  const response = await fetch('/api/' + path, { signal })
  if (!response.ok) throw new Error('HTTP ' + response.status)
  return response.json()
}

export function preview(minute: number, signal: AbortSignal) {
  return get<Report>('preview?minute=' + minute, signal)
}

export function replay(first: string, signal: AbortSignal) {
  return get<Replay>('replay?first=' + first, signal)
}

export function resultText(result: Replay) {
  const { version, epoch, effect } = result.state
  const message = result.switched ? '已回切，派单被拒绝' : '已占用派单资格，回切被拒绝'
  return message + ' · ' + version + ' / epoch ' + epoch + ' / ' + effect
}
