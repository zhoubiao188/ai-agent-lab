import type { ApprovalView, BenchResult, PolicyRow } from './types'

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await fetch(url, {
    headers: { 'Content-Type': 'application/json' },
    ...init
  })
  const text = await response.text()
  const body = text ? JSON.parse(text) : null
  if (!response.ok) {
    throw new Error(body?.message || `请求失败(${response.status})`)
  }
  return body as T
}

export function startRun(question: string, role: string) {
  return request<{ runId: string }>('/api/runs', {
    method: 'POST',
    body: JSON.stringify({ question, role, requestedBy: 'agent' })
  })
}

export function listApprovals() {
  return request<{ pending: ApprovalView[]; recent: ApprovalView[]; dedupeHits: number }>('/api/approvals')
}

export function decide(id: string, approver: string, approve: boolean, note: string) {
  return request<ApprovalView>(`/api/approvals/${id}/decision`, {
    method: 'POST',
    body: JSON.stringify({ approver, approve, note })
  })
}

export function listPolicy() {
  return request<PolicyRow[]>('/api/policy')
}

export function runBench() {
  return request<BenchResult>('/api/bench')
}

export function auditSummary() {
  return request<{ size: number; chainValid: boolean; head: string }>('/api/audit')
}
