import { createContext, useContext } from 'react'
import type { Budget, Goal } from './types'

export type Panel =
  | { kind: 'edit'; budget: Budget | null }
  | { kind: 'limits' | 'month' | 'newGoal' | 'profile' | 'newTransaction' }
  | { kind: 'transaction' | 'goal' | 'change' | 'notice' | 'changes'; id: string }
  | { kind: 'contribute'; goal: Goal }

type Navigation = {
  month: string
  open: (panel: Panel) => void
  finish: (message: string) => void
  transactions: (category?: string) => void
  goals: () => void
  period: (month: string) => void
}
export const NavigationContext = createContext<Navigation | null>(null)
export function useNavigation() {
  const nav = useContext(NavigationContext)
  if (!nav) throw new Error('Missing navigation')
  return nav
}
