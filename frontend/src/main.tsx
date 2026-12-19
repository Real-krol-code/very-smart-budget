import { StrictMode, useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider, useMutation } from '@tanstack/react-query'
import {
  Bell,
  ChartPie,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  CircleUserRound,
  Eye,
  EyeOff,
  History,
  LogOut,
  Plus,
  ReceiptText,
  Target,
} from 'lucide-react'

import './styles.css'
import './forms.css'
import './responsive.css'
import { ApiError, login, readSession, saveSession, useResource, type Session } from './api'
import { Brand, ErrorMessage, Sheet } from './ui'
import { currentMonth, monthName, shiftMonth } from './format'
import { NavigationContext, type Panel } from './navigation'
import { BudgetEditor, Limits, Overview } from './Budget'
import { GoalDetails, GoalForm, Goals, TopUp } from './Goals'
import {
  ChangeDetail,
  Changes,
  NoticeDetail,
  Notices,
  TransactionDetail,
  Transactions,
} from './Activity'
import type { NoticeSummary, Page } from './types'

const client = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 15000,
      refetchInterval: 60000,
      retry: (failures, error) => failures < 1 && (!(error instanceof ApiError) || error.status >= 500),
    },
  },
})

function SignIn({ start, expired }: { start: (session: Session) => void; expired: boolean }) {
  const [visible, setVisible] = useState(false)
  const auth = useMutation({
    mutationFn: (form: FormData) =>
      login(String(form.get('login')).trim(), String(form.get('password'))),
    onSuccess: start,
  })
  return (
    <main className="sign-in">
      <div className="login-art">
        <Brand />
        <img className="wallet" src="/wallet.webp" alt="" />
      </div>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault()
          auth.mutate(new FormData(e.currentTarget))
        }}
      >
        <h1>Вход в бюджет</h1>
        {expired && <p className="muted">Сессия завершена. Войдите ещё раз.</p>}
        <label>
          Почта
          <input
            name="login"
            required
            type="email"
            autoComplete="username"
            placeholder="mail@example.ru"
          />
        </label>
        <label>
          Пароль
          <span className="password">
            <input
              type={visible ? 'text' : 'password'}
              name="password"
              autoComplete="current-password"
              required
              placeholder="Введите пароль"
            />
            <button
              className="icon"
              aria-label={visible ? 'Скрыть пароль' : 'Показать пароль'}
              type="button"
              onClick={() => setVisible(!visible)}
            >
              {visible ? <EyeOff /> : <Eye />}
            </button>
          </span>
        </label>
        <ErrorMessage error={auth.error} />
        <button className="btn primary" disabled={auth.isPending}>
          {auth.isPending ? 'Входим…' : 'Войти'}
        </button>
      </form>
    </main>
  )
}

const tabs = [
  { id: 'home', name: 'Главная', icon: ChartPie },
  { id: 'operations', name: 'Операции', icon: ReceiptText },
  { id: 'goals', name: 'Цели', icon: Target },
  { id: 'history', name: 'История', icon: History },
] as const
type Tab = (typeof tabs)[number]['id']

function Workspace({ session, logout }: { session: Session; logout: () => void }) {
  const [tab, setTab] = useState<Tab>('home')
  const [month, setMonth] = useState(currentMonth)
  const [category, setCategory] = useState('')
  const [stack, setStack] = useState<Panel[]>([])
  const [toast, setToast] = useState('')
  const notices = useResource<Page<NoticeSummary>>('/notifications?limit=1')
  const [seen, setSeen] = useState(() => sessionStorage.getItem('budget.seen'))
  const latest = notices.data?.items[0]?.id
  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => setToast(''), 3000)
    return () => clearTimeout(timer)
  }, [toast])
  function open(panel: Panel) {
    setStack((prev) => [...prev, panel])
  }
  function close() {
    setStack([])
  }
  function finish(text: string) {
    close()
    setToast(text)
  }
  function navigate(next: Tab, filter = '') {
    setCategory(filter)
    setTab(next)
    close()
    window.scrollTo(0, 0)
  }
  function period(value: string) {
    setMonth(value)
    close()
  }
  function panelView(panel: Panel) {
    switch (panel.kind) {
      case 'profile':
        return [
          'Профиль',
          <div className="stack">
            <p>{session.login}</p>
            <button className="btn secondary" onClick={logout}>
              <LogOut />
              Выйти из аккаунта
            </button>
          </div>,
        ] as const
      case 'month':
        return ['Выберите месяц', <MonthPicker month={month} choose={period} />] as const
      case 'edit':
        return [
          panel.budget ? 'Изменить бюджет' : 'Создать бюджет',
          <BudgetEditor budget={panel.budget} />,
        ] as const
      case 'limits':
        return ['Лимиты по категориям', <Limits />] as const
      case 'transaction':
        return ['Операция', <TransactionDetail id={panel.id} />] as const
      case 'newGoal':
        return ['Новая цель', <GoalForm />] as const
      case 'goal':
        return ['Цель накопления', <GoalDetails id={panel.id} />] as const
      case 'contribute':
        return ['Пополнить цель', <TopUp goal={panel.goal} />] as const
      case 'changes':
        return ['История операции', <Changes id={panel.id} />] as const
      case 'change':
        return ['Изменение категории', <ChangeDetail id={panel.id} />] as const
      case 'notices':
        return ['Уведомления', <Notices />] as const
      case 'notice':
        return ['Уведомление', <NoticeDetail id={panel.id} />] as const
    }
  }
  const active = stack.at(-1)
  const dialog = active ? panelView(active) : null
  return (
    <NavigationContext.Provider
      value={{
        month,
        open,
        finish,
        period,
        transactions: (id) => navigate('operations', id),
        goals: () => navigate('goals'),
      }}
    >
      <header className="topbar">
        <div className="wrap top-inner">
          <button onClick={() => navigate('home')}>
            <Brand />
          </button>
          <nav aria-label="Главное меню">
            {tabs.map(({ id, name, icon: Icon }) => (
              <button
                key={id}
                aria-current={tab === id ? 'page' : undefined}
                onClick={() => navigate(id)}
              >
                <Icon size={22} />
                {name}
              </button>
            ))}
          </nav>
          <div className="tools">
            <button
              className="icon bell"
              aria-label="Уведомления"
              onClick={() => {
                open({ kind: 'notices' })
                if (latest) {
                  sessionStorage.setItem('budget.seen', latest)
                  setSeen(latest)
                }
              }}
            >
              <Bell size={22} />
              {latest && latest !== seen && <i />}
            </button>
            <button
              className="icon avatar"
              aria-label="Профиль"
              onClick={() => open({ kind: 'profile' })}
            >
              <CircleUserRound size={25} />
            </button>
          </div>
        </div>
      </header>
      <main className="wrap workspace">
        <div className="page-head">
          <h1>
            {
              {
                home: 'Мой бюджет',
                goals: 'Цели накопления',
                operations: 'Операции',
                history: 'История изменений',
              }[tab]
            }
          </h1>
          {(tab === 'home' || tab === 'operations') && (
            <div className="month">
              <button
                className="icon"
                aria-label="Предыдущий месяц"
                onClick={() => period(shiftMonth(month, -1))}
              >
                <ChevronLeft />
              </button>
              <button className="month-label" onClick={() => open({ kind: 'month' })}>
                {monthName(month)}
                <ChevronDown size={16} />
              </button>
              <button
                className="icon"
                aria-label="Следующий месяц"
                onClick={() => period(shiftMonth(month, 1))}
              >
                <ChevronRight />
              </button>
            </div>
          )}
          {tab === 'goals' && (
            <button className="btn primary" onClick={() => open({ kind: 'newGoal' })}>
              <Plus />
              Новая цель
            </button>
          )}
        </div>
        {tab === 'home' && <Overview />}
        {tab === 'operations' && <Transactions key={category} filter={category} />}
        {tab === 'goals' && <Goals />}
        {tab === 'history' && (
          <section className="card">
            <Changes />
          </section>
        )}
      </main>
      {dialog && (
        <Sheet
          title={dialog[0]}
          key={stack.length}
          close={close}
          back={stack.length > 1 ? () => setStack(stack.slice(0, -1)) : undefined}
        >
          {dialog[1]}
        </Sheet>
      )}
      {toast && (
        <div className="toast" role="status">
          {toast}
        </div>
      )}
    </NavigationContext.Provider>
  )
}

function MonthPicker({ month, choose }: { month: string; choose: (m: string) => void }) {
  const [year, setYear] = useState(Number(month.slice(0, 4)))
  return (
    <div className="stack">
      <div className="between">
        <button
          className="icon"
          aria-label="Предыдущий год"
          disabled={year <= 1}
          onClick={() => setYear(year - 1)}
        >
          <ChevronLeft />
        </button>
        <h3>{year}</h3>
        <button
          className="icon"
          aria-label="Следующий год"
          disabled={year >= 9999}
          onClick={() => setYear(year + 1)}
        >
          <ChevronRight />
        </button>
      </div>
      <div className="months">
        {Array.from({ length: 12 }, (_, i) => {
          const value = String(year).padStart(4, '0') + '-' + String(i + 1).padStart(2, '0')
          return (
            <button
              className={'btn ' + (month === value ? 'primary' : 'secondary')}
              key={value}
              onClick={() => choose(value)}
            >
              {monthName(value).split(' ')[0]}
            </button>
          )
        })}
      </div>
      <button className="link" onClick={() => choose(currentMonth())}>
        Текущий месяц
      </button>
    </div>
  )
}

function App() {
  const [session, setSession] = useState(readSession)
  const [expired, setExpired] = useState(false)
  function signOut(expired: boolean) {
    client.clear()
    saveSession(null)
    setSession(null)
    setExpired(expired)
  }
  useEffect(() => {
    if (!session) return
    function expire() {
      signOut(true)
    }
    const timeout = setTimeout(expire, session.expires - Date.now())
    window.addEventListener('sessionexpired', expire)
    return () => {
      clearTimeout(timeout)
      window.removeEventListener('sessionexpired', expire)
    }
  }, [session])
  return session ? (
    <Workspace session={session} logout={() => signOut(false)} />
  ) : (
    <SignIn
      expired={expired}
      start={(value) => {
        saveSession(value)
        setSession(value)
      }}
    />
  )
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={client}>
      <App />
    </QueryClientProvider>
  </StrictMode>,
)
