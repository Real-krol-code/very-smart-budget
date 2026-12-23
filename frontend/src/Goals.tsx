import { useState } from 'react'
import { ChevronRight, Laptop, Plane, ShieldCheck, Target } from 'lucide-react'
import { useResource, useSave } from './api'
import { dateLabel, hundredths, isoDay, rub } from './format'
import { useNavigation } from './navigation'
import type { Goal } from './types'
import { Decimal, ErrorMessage, Progress, Result } from './ui'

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
        {rub(goal.savedMinor)} <span className="muted">из {rub(goal.targetMinor)}</span>
      </span>
      <Progress
        value={goal.progressBasisPoints / 100}
        color={goal.status === 'ACHIEVED' ? '#18ac79' : undefined}
      />
      <span className="between muted">
        <span>
          {goal.status === 'ACHIEVED'
            ? 'Достигнута'
            : goal.status === 'OVERDUE'
              ? 'Срок истёк'
              : goal.deadline
                ? 'До ' + dateLabel(goal.deadline)
                : 'Без срока'}
        </span>
        <span>{Math.floor(goal.progressBasisPoints / 100)}%</span>
      </span>
    </button>
  )
}

export function GoalPreview() {
  const { goals, open } = useNavigation()
  const query = useResource<Goal[]>('/goals')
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
        {(items) => {
          const active = items.filter((goal) => goal.status === 'ACTIVE').slice(0, 3)
          return active.length ? (
            <div className="goal-grid">
              {active.map((goal) => (
                <GoalCard goal={goal} key={goal.id} />
              ))}
            </div>
          ) : (
            <button className="btn secondary" onClick={() => open({ kind: 'newGoal' })}>
              Создать цель
            </button>
          )
        }}
      </Result>
    </section>
  )
}

export function Goals() {
  const query = useResource<Goal[]>('/goals')
  return (
    <section className="card">
      <Result query={query}>
        {(items) =>
          items.length ? (
            <div className="goal-grid">
              {items.map((goal) => (
                <GoalCard goal={goal} key={goal.id} />
              ))}
            </div>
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
          </div>
          <div>
            <div className="between">
              <strong>
                {rub(g.savedMinor)} из {rub(g.targetMinor)}
              </strong>
              <span>{(g.progressBasisPoints / 100).toLocaleString('ru-RU')}%</span>
            </div>
            <Progress value={g.progressBasisPoints / 100} />
          </div>
          <dl>
            <dt>Статус</dt>
            <dd>
              {g.status === 'ACHIEVED'
                ? 'Достигнута'
                : g.status === 'OVERDUE'
                  ? 'Срок истёк'
                  : g.status === 'ACTIVE'
                    ? 'Копим'
                    : 'Неактивна'}
            </dd>
            <dt>Срок</dt>
            <dd>{g.deadline ? dateLabel(g.deadline) : 'Без срока'}</dd>
            <dt>Осталось</dt>
            <dd>{rub(g.remainingMinor)}</dd>
            {g.status === 'ACTIVE' && g.recommendedMonthlyMinor !== null && (
              <>
                <dt>Взнос в месяц</dt>
                <dd>{rub(g.recommendedMonthlyMinor)}</dd>
              </>
            )}
          </dl>
          {g.status === 'ACTIVE' && (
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
  const { finish, open } = useNavigation()
  const [amount, setAmount] = useState('')
  const [name, setName] = useState('')
  const [date, setDate] = useState('')
  const save = useSave<Goal>((goal) => {
    finish('Цель создана')
    open({ kind: 'goal', id: goal.id })
  })
  const today = isoDay()
  const valid = hundredths(amount) > 0 && name.trim() && date >= today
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
              targetMinor: hundredths(amount),
              deadline: date,
            },
          })
      }}
    >
      <label>
        Название
        <input
          autoFocus
          maxLength={120}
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
        <input type="date" required min={today} value={date} onChange={(e) => setDate(e.target.value)} />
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
  const value = hundredths(amount)
  const valid = value > 0 && value <= goal.remainingMinor
  const save = useSave<{ goal: Goal }>(({ goal: updated }) =>
    finish(updated.status === 'ACHIEVED' ? 'Цель достигнута!' : 'Взнос учтён'),
  )
  return (
    <form
      className="stack"
      onSubmit={(e) => {
        e.preventDefault()
        if (valid)
          save.mutate({ path: '/goals/' + goal.id + '/contributions', body: { amountMinor: value } })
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
      <button
        type="button"
        className="link"
        onClick={() => setAmount(String(goal.remainingMinor / 100))}
      >
        Весь остаток · {rub(goal.remainingMinor)}
      </button>
      {amount && !valid && <p className="error">Укажите сумму от 0,01 до {rub(goal.remainingMinor)}.</p>}
      <p className="muted">Взнос учитывается в цели. Деньги со счёта не списываются.</p>
      <ErrorMessage error={save.error} />
      <button className="btn primary" disabled={!valid || save.isPending}>
        Учесть взнос
      </button>
    </form>
  )
}
