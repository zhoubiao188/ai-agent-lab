export const events = {
  CALLBACK_PAID: '回调 · 退款成功',
  NOT_FOUND: '查单 · 暂无记录',
  PROCESSING: '查单 · 处理中',
  QUERY_PAID: '查单 · 退款成功',
  FINAL_REJECTED: '查单 · 最终拒绝',
  WRONG_AMOUNT: '回调 · 金额 29.90 元'
}

export type EventName = keyof typeof events
export const choices = Object.keys(events) as EventName[]
export const initial: EventName[] = ['CALLBACK_PAID', 'NOT_FOUND']

type Outcome = 'UNKNOWN' | 'PAID' | 'REJECTED' | 'REVIEW'
export const actions = {
  QUERY_ORIGINAL: '继续查原单',
  STOP_PAID: '停止重试，已退款',
  STOP_REJECTED: '停止重试，已拒绝',
  MANUAL_REVIEW: '转人工复核'
}

export interface Step {
  event: EventName
  lastWrite: Outcome
  merged: Outcome
  action: keyof typeof actions
}

export async function replay(sequence: EventName[], signal: AbortSignal): Promise<Step[]> {
  const response = await fetch('/api/replay', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(sequence),
    signal
  })
  if (!response.ok) throw new Error('HTTP ' + response.status)
  return response.json()
}
