import { useState } from 'react'
import { ChevronRight, Laptop, Plane, ShieldCheck, Target } from 'lucide-react'
import { usePages, useResource, useSave } from './api'
import { dateLabel, hundredths, money, nextDay } from './format'
import { useNavigation } from './navigation'
import type { Goal, Page } from './types'
import { Decimal, ErrorMessage, More, Progress, Result } from './ui'

function GoalCard({ goal }: { goal: Goal }) {
  const { open } = useNavigation()
  const Icon = /отпуск|путеш|море/i.test(goal.name)
    ? Plane
    : /ноут|компьютер/i.test(goal.name)
      ? Laptop
      : /подушк|резерв/i.test(goal.name)
        ? ShieldCheck
        : Target
  return (
    <button className="goal" onClick={() => open({ kind: 'goal', id: goal.id })}>
      <span className="between">
        <span className="badge">
          <Icon />
        </span>
        <ChevronRight size={19} />
      </span>
      <strong>{goal.name}</strong>
      <span className="saved">
        {money(goal.savedAmount, goal.currency)}{' '}
        <span className="muted">из {money(goal.targetAmount, goal.currency)}</span>
      </span>
      <Progress value={goal.progressPercent} color={goal.achieved ? '#18ac79' : undefined} />
      <span className="between muted">
        <span>
          {goal.achieved
            ? 'Достигнута'
            : goal.overdue
              ? 'Срок истёк'
              : 'До ' + dateLabel(goal.targetDate)}
        </span>
        <span>{Math.floor(goal.progressPercent)}%</span>
      </span>
    </button>
  )
}

export function GoalPreview() {
  const { goals, open } = useNavigation()
  const query = useResource<Page<Goal>>('/goals?limit=3&status=ACTIVE')
  return (
    <section className="card goal-preview">
      <div className="between section-heading">
        <h2>Цели накопления</h2>
        <button className="link" onClick={goals}>
          Все цели
          <ChevronRight />
        </button>
      </div>
      <Result query={query}>
        {({ items }) =>
          items.length ? (
            <div className="goal-grid">
              {items.map((goal) => (
                <GoalCard goal={goal} key={goal.id} />
              ))}
            </div>
          ) : (
            <button className="btn secondary" onClick={() => open({ kind: 'newGoal' })}>
              Создать цель
            </button>
          )
        }
      </Result>
    </section>
  )
}
export function Goals() {
  const query = usePages<Goal>('/goals')
  return (
    <section className="card">
      <Result query={query}>
        {({ pages }) =>
          pages[0].items.length ? (
            <>
              <div className="goal-grid">
                {pages
                  .flatMap((p) => p.items)
                  .map((goal) => (
                    <GoalCard goal={goal} key={goal.id} />
                  ))}
              </div>
              <More query={query} />
            </>
          ) : (
            <div className="empty">Создайте первую цель, чтобы рассчитать ежемесячный взнос.</div>
          )
        }
      </Result>
    </section>
  )
}
export function GoalDetails({ id }: { id: string }) {
  const { open } = useNavigation()
  const query = useResource<Goal>('/goals/' + id)
  return (
    <Result query={query}>
      {(g) => (
        <div className="stack">
          <div>
            <h3>{g.name}</h3>
            {g.description && <p className="muted">{g.description}</p>}
          </div>
          <div>
            <div className="between">
              <strong>
                {money(g.savedAmount, g.currency)} из {money(g.targetAmount, g.currency)}
              </strong>
              <span>{g.progressPercent.toLocaleString('ru-RU')}%</span>
            </div>
            <Progress value={g.progressPercent} />
          </div>
          <dl>
            <dt>Статус</dt>
            <dd>
              {g.achieved
                ? 'Достигнута'
                : g.overdue
                  ? 'Срок истёк'
                  : g.status === 'ACTIVE'
                    ? 'Копим'
                    : 'Неактивна'}
            </dd>
            <dt>Срок</dt>
            <dd>{dateLabel(g.targetDate)}</dd>
            <dt>Осталось</dt>
            <dd>{money(g.remainingAmount, g.currency)}</dd>
            {!g.achieved && !g.overdue && g.recommendedMonthlyContribution !== null && (
              <>
                <dt>Взнос в месяц</dt>
                <dd>{money(g.recommendedMonthlyContribution, g.currency)}</dd>
              </>
            )}
          </dl>
          {g.status === 'ACTIVE' && !g.achieved && !g.overdue && (
            <button className="btn primary" onClick={() => open({ kind: 'contribute', goal: g })}>
              Пополнить
            </button>
          )}
        </div>
      )}
    </Result>
  )
}
export function GoalForm() {
  const { finish } = useNavigation()
  const [amount, setAmount] = useState('')
  const [name, setName] = useState('')
  const [date, setDate] = useState('')
  const save = useSave(() => finish('Цель создана'))
  const valid = hundredths(amount) > 0 && name.trim() && date >= nextDay()
  return (
    <form
      className="stack"
      onSubmit={(e) => {
        e.preventDefault()
        if (valid)
          save.mutate({
            path: '/goals',
            body: {
              name: name.trim(),
              targetAmount: hundredths(amount) / 100,
              currency: 'RUB',
              targetDate: date,
            },
          })
      }}
    >
      <label>
        Название
        <input
          autoFocus
          maxLength={150}
          required
          placeholder="Например, отпуск"
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
      </label>
      <label>
        Сколько хотите накопить
        <Decimal label="Целевая сумма" value={amount} onChange={setAmount} />
      </label>
      {amount && !(hundredths(amount) > 0) && (
        <p className="error">Введите положительную сумму с точностью до копейки.</p>
      )}
      <label>
        К какой дате
        <input
          type="date"
          required
          min={nextDay()}
          value={date}
          onChange={(e) => setDate(e.target.value)}
        />
      </label>
      <ErrorMessage error={save.error} />
      <button className="btn primary" disabled={!valid || save.isPending}>
        Создать цель
      </button>
    </form>
  )
}
export function TopUp({ goal }: { goal: Goal }) {
  const { finish } = useNavigation()
  const [amount, setAmount] = useState('')
  const value = hundredths(amount) / 100
  const valid = value > 0 && value <= goal.remainingAmount
  const save = useSave(() => finish(value === goal.remainingAmount ? 'Цель достигнута!' : 'Взнос учтён'))
  return (
    <form
      className="stack"
      onSubmit={(e) => {
        e.preventDefault()
        if (valid) save.mutate({ path: '/goals/' + goal.id + '/contributions', body: { amount: value } })
      }}
    >
      <h3>{goal.name}</h3>
      <label>
        Сумма взноса
        <Decimal
          label="Сумма взноса"
          value={amount}
          onChange={setAmount}
          suffix={goal.currency === 'RUB' ? '₽' : goal.currency}
        />
      </label>
      <button type="button" className="link" onClick={() => setAmount(String(goal.remainingAmount))}>
        Весь остаток · {money(goal.remainingAmount, goal.currency)}
      </button>
      {amount && !valid && (
        <p className="error">Укажите сумму от 0,01 до {money(goal.remainingAmount, goal.currency)}.</p>
      )}
      <p className="muted">Взнос учитывается в цели. Деньги со счёта не списываются.</p>
      <ErrorMessage error={save.error} />
      <button className="btn primary" disabled={!valid || save.isPending}>
        Учесть взнос
      </button>
    </form>
  )
}
