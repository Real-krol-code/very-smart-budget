import { useState } from 'react'
import { ChevronRight, Pencil, Plus, Wallet } from 'lucide-react'
import { useResource, useSave } from './api'
import { currentMonth, hundredths, limits, monthName, rub } from './format'
import type { Budget, Category, Dashboard, Usage } from './types'
import { useNavigation } from './navigation'
import { CategoryIcon, categoryStyle, Decimal, ErrorMessage, Progress, Result } from './ui'
import { Recent } from './Activity'
import { GoalPreview } from './Goals'

function useDashboard() {
  const { month } = useNavigation()
  return useResource<Dashboard>('/dashboard?month=' + month)
}
export function Overview() {
  const data = useDashboard()
  const cats = useResource<Category[]>('/categories')
  return (
    <Result query={data}>
      {(dashboard) => (
        <>
          <Summary dashboard={dashboard} />
          <div className="overview">
            <section className="card breakdown">
              <Result query={cats}>
                {(categories) => <Breakdown dashboard={dashboard} categories={categories} />}
              </Result>
            </section>
            <Recent top={dashboard.topExpenses} />
          </div>
          <GoalPreview />
        </>
      )}
    </Result>
  )
}
function Summary({ dashboard }: { dashboard: Dashboard }) {
  const { month, open } = useNavigation()
  const { budget, totalSpentMinor: spent } = dashboard
  const remaining = (budget?.plannedIncomeMinor ?? 0) - spent
  return (
    <section className="hero">
      <div className="hero-copy">
        {budget ? (
          <>
            <div className="hero-label">
              {remaining < 0 ? 'Сверх бюджета' : 'Осталось в бюджете'}
              {month === currentMonth() && (
                <button
                  className="icon"
                  aria-label="Изменить бюджет"
                  title="Изменить бюджет"
                  onClick={() => open({ kind: 'edit', budget })}
                >
                  <Pencil size={16} />
                </button>
              )}
            </div>
            <strong className="balance">{rub(Math.abs(remaining))}</strong>
            <Progress
              value={(100 * spent) / budget.plannedIncomeMinor}
              color={remaining < 0 ? '#bf3429' : undefined}
            />
            <div className="between totals">
              <div>
                Потрачено <b>{rub(spent)}</b>
              </div>
              <div>
                Бюджет <b>{rub(budget.plannedIncomeMinor)}</b>
              </div>
            </div>
          </>
        ) : (
          <>
            <h2>Бюджет не задан</h2>
            <p>Распределите доход по категориям, чтобы видеть остаток и следить за лимитами.</p>
            <button className="btn dark" onClick={() => open({ kind: 'edit', budget: null })}>
              <Plus />
              Создать бюджет
            </button>
          </>
        )}
      </div>
      <img className="wallet" src="/wallet.webp" alt="" />
    </section>
  )
}

function rows(d: Dashboard, categories: Category[]) {
  const entries = d.categories.map((row) => ({
    ...row,
    name: categories.find((c) => c.id === row.categoryId)?.name ?? 'Недоступная категория',
  }))
  if (d.uncategorizedSpentMinor > 0)
    entries.push({
      name: 'Без категории',
      categoryId: '',
      spentMinor: d.uncategorizedSpentMinor,
      remainingMinor: 0,
      limitMinor: 0,
      usedBasisPoints: null,
    })
  return entries.sort((a, b) => b.spentMinor - a.spentMinor)
}

function Breakdown({ dashboard, categories }: { dashboard: Dashboard; categories: Category[] }) {
  const { open, transactions } = useNavigation()
  const total = dashboard.totalSpentMinor
  const spending = rows(dashboard, categories).filter((row) => row.spentMinor > 0)
  const [hover, setHover] = useState<string>()
  const selected = spending.find((row) => row.categoryId === hover)
  const [expanded, expand] = useState(false)
  const full = expanded || spending.length <= 6
  const visible = full ? spending : spending.slice(0, 5)
  const parts = visible.map((row) => ({ amount: row.spentMinor, name: row.name, id: row.categoryId }))
  if (!full)
    parts.push({
      amount: total - visible.reduce((sum, item) => sum + item.spentMinor, 0),
      name: 'Остальное',
      id: 'other',
    })
  const segments = parts.map((item, i) => ({
    ...item,
    size: (100 * item.amount) / total,
    offset: (100 * parts.slice(0, i).reduce((sum, p) => sum + p.amount, 0)) / total,
    color: categoryStyle(item.name).color,
  }))
  return (
    <>
      <div className="between section-heading">
        <h2>Расходы по категориям</h2>
        <button className="link" onClick={() => open({ kind: 'limits' })}>
          Лимиты
          <ChevronRight />
        </button>
      </div>
      {!total ? (
        <div className="empty">
          <Wallet />
          <p>В этом месяце расходов нет</p>
        </div>
      ) : (
        <div className="chart-layout">
          <div className="chart">
            <svg viewBox="0 0 110 110" aria-hidden>
              {segments.map((item) => {
                const gap = segments.length === 1 ? 0 : Math.min(0.75, item.size * 0.15)
                return (
                  <circle
                    key={item.id}
                    cx="55"
                    cy="55"
                    r="47"
                    fill="none"
                    stroke={item.color}
                    strokeWidth={item.id === hover ? 15 : 12}
                    pathLength="100"
                    strokeDasharray={String(item.size - gap) + ' 100'}
                    strokeDashoffset={-item.offset - gap / 2}
                    transform="rotate(-90 55 55)"
                    onMouseEnter={() => setHover(item.id)}
                    onMouseLeave={() => setHover(undefined)}
                  />
                )
              })}
            </svg>
            <div className="chart-label">
              <span>{selected?.name ?? 'Всего'}</span>
              <strong>{rub(selected?.spentMinor ?? total)}</strong>
            </div>
          </div>
          <div className="legend">
            {segments.map((item) => (
              <button
                key={item.id}
                onMouseEnter={() => setHover(item.id)}
                onMouseLeave={() => setHover(undefined)}
                onClick={() => (item.id === 'other' ? expand(true) : transactions(item.id || 'none'))}
              >
                <i style={{ backgroundColor: item.color }} />
                <span>{item.name}</span>
                <b>{rub(item.amount)}</b>
              </button>
            ))}
          </div>
        </div>
      )}
    </>
  )
}
export function Limits() {
  const data = useDashboard()
  const cats = useResource<Category[]>('/categories')
  const { open, transactions, month } = useNavigation()
  return (
    <Result query={data}>
      {(d) => (
        <Result query={cats}>
          {(categories) => (
            <div className="stack">
              <p className="muted">
                {monthName(month)} · Потрачено {rub(d.totalSpentMinor)}
              </p>
              {rows(d, categories).map((row) => (
                <button
                  className="limit"
                  key={row.categoryId}
                  onClick={() => transactions(row.categoryId || 'none')}
                >
                  <CategoryIcon name={row.name} />
                  <div>
                    <div className="between">
                      <strong>{row.name}</strong>
                      <b>{rub(row.spentMinor)}</b>
                    </div>
                    <UsageBar row={row} />
                  </div>
                </button>
              ))}
              {(!d.budget || month === currentMonth()) && (
                <button className="btn primary" onClick={() => open({ kind: 'edit', budget: d.budget })}>
                  {d.budget ? 'Изменить бюджет' : 'Создать бюджет'}
                </button>
              )}
            </div>
          )}
        </Result>
      )}
    </Result>
  )
}
function UsageBar({ row }: { row: Usage }) {
  if (!row.limitMinor) return <span className="muted">Без лимита</span>
  const used = (row.spentMinor / row.limitMinor) * 100
  return (
    <>
      <Progress value={used} color={used >= 100 ? '#e14a4a' : used >= 80 ? '#ee9d19' : '#4284fa'} />
      <div className="between muted">
        <span className={used > 100 ? 'negative' : ''}>
          {used > 100 ? 'Сверх лимита ' : 'Осталось '}
          {rub(Math.abs(row.remainingMinor))}
        </span>
        <span>из {rub(row.limitMinor)}</span>
      </div>
    </>
  )
}

export function BudgetEditor({ budget }: { budget: Budget | null }) {
  const query = useResource<Category[]>('/categories')
  return (
    <Result query={query}>
      {(categories) =>
        categories.length ? (
          <AllocationForm categories={categories} budget={budget} />
        ) : (
          <p>Для этого профиля пока нет доступных категорий расходов. Обратитесь к администратору.</p>
        )
      }
    </Result>
  )
}
function AllocationForm({ categories, budget }: { categories: Category[]; budget: Budget | null }) {
  const { month, finish } = useNavigation()
  const save = useSave(() => finish('Бюджет сохранён'))
  const [income, setIncome] = useState(budget ? String(budget.plannedIncomeMinor / 100) : '')
  const [values, setValues] = useState<Record<string, string>>(() =>
    Object.fromEntries(
      (budget?.allocations ?? []).map((a) => [a.categoryId, String(a.shareBasisPoints / 100)]),
    ),
  )
  const plannedIncomeMinor = hundredths(income)
  const shares = categories.map((c) => ({
    categoryId: c.id,
    shareBasisPoints: hundredths(values[c.id] || '0'),
  }))
  const sum = shares.reduce((s, c) => s + c.shareBasisPoints, 0)
  const valid = plannedIncomeMinor > 0 && sum === 10000
  const preview = valid ? limits(plannedIncomeMinor, shares) : null
  function divide() {
    const base = Math.floor(10000 / categories.length)
    setValues(
      Object.fromEntries(
        categories.map((c, i) => [c.id, String((base + Number(i < 10000 % categories.length)) / 100)]),
      ),
    )
  }
  return (
    <form
      className="stack"
      onSubmit={(e) => {
        e.preventDefault()
        if (!valid) return
        const body = { plannedIncomeMinor, allocations: shares.filter((s) => s.shareBasisPoints > 0) }
        save.mutate(
          budget
            ? {
                path: '/budgets/' + budget.id,
                method: 'PUT',
                body: { ...body, version: budget.version },
              }
            : { path: '/budgets', body: { ...body, month } },
        )
      }}
    >
      <label>
        Плановый доход · {monthName(month)}
        <Decimal label="Плановый доход" value={income} onChange={setIncome} placeholder="100 000" />
      </label>
      {income && !(plannedIncomeMinor > 0) && (
        <p className="error">Введите доход больше нуля с точностью до копейки.</p>
      )}
      <div className="between">
        <strong>Категории</strong>
        <button type="button" className="link" onClick={divide}>
          Разделить поровну
        </button>
      </div>
      <div>
        {categories.map((c) => (
          <div className="allocation" key={c.id}>
            <CategoryIcon name={c.name} />
            <div>
              {c.name}
              <small>{preview ? rub(preview.get(c.id)!) : null}</small>
            </div>
            <Decimal
              label={c.name}
              value={values[c.id] ?? ''}
              onChange={(value) => setValues({ ...values, [c.id]: value })}
              suffix="%"
            />
          </div>
        ))}
      </div>
      <div className="sticky-bottom">
        <div className={sum === 10000 ? 'positive' : 'negative'} aria-live="polite">
          {Number.isFinite(sum)
            ? 'Распределено ' + (sum / 100).toLocaleString('ru-RU') + '% из 100%'
            : 'Проверьте доли. Допустимы две цифры после запятой.'}
        </div>
        <ErrorMessage error={save.error} />
        <button className="btn primary wide" disabled={!valid || save.isPending}>
          Сохранить бюджет
        </button>
      </div>
    </form>
  )
}
