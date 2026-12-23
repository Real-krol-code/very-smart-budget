export type Category = { id: string; name: string }
export type Share = { categoryId: string; shareBasisPoints: number }
export type Budget = {
  id: string
  month: string
  version: number
  plannedIncomeMinor: number
  allocations: (Share & { limitMinor: number })[]
}
export type Usage = {
  categoryId: string
  spentMinor: number
  limitMinor: number
  remainingMinor: number
  usedBasisPoints: number | null
}
export type Dashboard = {
  month: string
  budget: Budget | null
  totalSpentMinor: number
  uncategorizedSpentMinor: number
  categories: Usage[]
  topExpenses: Transaction[]
}
export type Transaction = {
  id: string
  occurredAt: string
  amountMinor: number
  currency: string
  direction: 'DEBIT' | 'CREDIT'
  merchant?: string
  description: string
  mcc?: string
  category: Category | null
  version: number
}
export type Goal = {
  id: string
  name: string
  currency: string
  targetMinor: number
  savedMinor: number
  remainingMinor: number
  progressBasisPoints: number
  deadline: string | null
  remainingMonths: number
  recommendedMonthlyMinor: number | null
  status: 'ACTIVE' | 'ACHIEVED' | 'OVERDUE'
}
export type NoticeSummary = { id: string; type: string; text: string; createdAt: string }
export type Notice = NoticeSummary & {
  month: string
  category: Category
  spentMinor: number
  limitMinor: number
  objectUrl: string | null
}
export type ChangeSummary = { id: string; type: string; changedAt: string }
export type Change = ChangeSummary & {
  transactionId: string
  objectUrl: string | null
  previousCategory: Category | null
  newCategory: Category | null
  initiator: { type: string }
}
export type Page<T> = { items: T[]; nextCursor: string | null }
