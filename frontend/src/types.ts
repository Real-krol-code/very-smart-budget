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
  topExpenses: {
    id: string
    occurredAt: string
    amountMinor: number
    merchant?: string
    description: string
    category: Category | null
  }[]
}
// The list and details endpoints return decimal amounts, unlike dashboard.topExpenses.
export type Transaction = {
  id: string
  occurredAt: string
  amount: number
  currency: string
  type: 'EXPENSE' | 'INCOME' | 'TRANSFER'
  merchantName: string | null
  description: string | null
  mcc: string | null
  categoryId: string | null
  categoryName: string | null
  version: number
  classificationMethod: string
}
export type Goal = {
  id: string
  name: string
  description: string | null
  currency: string
  targetAmount: number
  savedAmount: number
  remainingAmount: number
  progressPercent: number
  targetDate: string
  recommendedMonthlyContribution: number | null
  status: string
  achieved: boolean
  overdue: boolean
}
export type NoticeSummary = { id: string; type: string; text: string; createdAt: string }
export type Notice = NoticeSummary & {
  month: string
  category: Category
  spentMinor: number
  limitMinor: number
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
