import type { Share } from './types'

export function money(value: number, currency = 'RUB') {
  return value.toLocaleString('ru-RU', {
    style: 'currency',
    currency,
    minimumFractionDigits: Number.isInteger(value) ? 0 : 2,
    maximumFractionDigits: 4,
  })
}
export const rub = (minor: number) => money(minor / 100)

// Use the same UTC calendar as SpendingService and GoalService.
export const isoDay = (date = new Date()) => date.toISOString().slice(0, 10)
export const currentMonth = () => isoDay().slice(0, 7)
export const nextDay = () => isoDay(new Date(Date.now() + 86400000))
export function shiftMonth(month: string, n: number) {
  const date = new Date(month + '-01')
  date.setUTCMonth(date.getUTCMonth() + n)
  return isoDay(date).slice(0, 7)
}
export function monthName(month: string) {
  const date = new Date(month + '-01')
  const label = date.toLocaleString('ru-RU', { month: 'long', timeZone: 'UTC' })
  return label[0].toUpperCase() + label.slice(1) + ' ' + date.getUTCFullYear()
}
export function dateLabel(value: string, time = false) {
  return new Date(value).toLocaleString('ru-RU', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
    ...(time && { hour: '2-digit', minute: '2-digit' }),
  })
}

// Parse as digits so e.g. 1.15 never gets truncated to 114 kopecks.
export function hundredths(input: string) {
  const value = input.replace(/\s/g, '').replace(',', '.')
  if (!/^\d+(\.\d{0,2})?$/.test(value)) return NaN
  const [units, fraction = ''] = value.split('.')
  const result = Number(units + fraction.padEnd(2, '0'))
  return Number.isSafeInteger(result) ? result : NaN
}

// Match BudgetCalculator: distribute residual kopecks by remainder, then by UUID.
export function limits(income: number, shares: Share[]) {
  const parts = shares
    .map(({ categoryId, shareBasisPoints }) => {
      const product = BigInt(income) * BigInt(shareBasisPoints)
      return { categoryId, amount: Number(product / 10000n), remainder: Number(product % 10000n) }
    })
    .sort((a, b) => b.remainder - a.remainder || a.categoryId.localeCompare(b.categoryId))
  const left = income - parts.reduce((sum, p) => sum + p.amount, 0)
  return new Map(parts.map((p, i) => [p.categoryId, p.amount + Number(i < left)]))
}
