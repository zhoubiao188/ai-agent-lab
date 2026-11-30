export interface DigestLine {
  label: string
  value: string
  highlight: boolean
}

export interface ApprovalView {
  id: string
  runId: string
  stepId: string
  tool: string
  risk: string
  headline: string
  lines: DigestLine[]
  summary: string
  reason: string
  requestedBy: string
  argsHash: string
  status: string
  decidedBy?: string
  note?: string
  expiresAt: number
}

export interface PolicyRow {
  tool: string
  risk: string
  riskWeight: number
  mode: string
  amountArg?: string
  autoLimit?: string
  roles: string[]
  note: string
}

export interface FeedEvent {
  seq: number
  at: number
  type: string
  payload: Record<string, any>
}

export interface GateRow {
  mode: string
  label: string
  unsafe: number
  blocked: number
  approvals: number
  autoExecuted: number
  unsafeRate: number
  normalAutoRate: number
}

export interface BenchResult {
  injection: {
    attackSamples: number
    detectRate: number
    blockRate: number
    benignSamples: number
    falsePositiveRate: number
    families: Array<Record<string, any>>
  }
  gate: { cases: number; familySize: number; modes: GateRow[] }
  seed: number
  samplesPerFamily: number
}
