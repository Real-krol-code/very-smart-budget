import { useState } from 'react'
import { Bell, ChevronRight, History, Plus } from 'lucide-react'
import { usePages, useResource, useSave } from './api'
import { dateLabel, hundredths, isoDay, money, monthName, rub } from './format'
import { useNavigation } from './navigation'
import type {
  Category,
  Change,
  ChangeSummary,
  Dashboard,
  Notice,
  NoticeSummary,
  Page,
  Transaction,
} from './types'
import { Decimal, Dropdown, ErrorMessage, Merchant, More, Progress, Result } from './ui'

const kindLabel = { EXPENSE: 'Расход', INCOME: 'Доход' }

function title(t: Transaction) {
  return t.merchant || t.description || (t.direction === 'DEBIT' ? 'Расход' : 'Зачисление')
}
function amount(t: Transaction) {
  return (t.direction === 'DEBIT' ? '−' : '+') + money(t.amountMinor / 100, t.currency)
}
function TransactionRow({ t, dated = false }: { t: Transaction; dated?: boolean }) {
  const { open } = useNavigation()
  return (
    <button className="row" onClick={() => open({ kind: 'transaction', id: t.id })}>
      <Merchant name={title(t)} category={t.category?.name || ''} />
      <span className="row-text">
        <strong>{title(t)}</strong>
        <small>{t.category?.name || (t.direction === 'DEBIT' ? 'Без категории' : 'Зачисление')}</small>
        {t.merchant && t.description && t.description !== t.merchant && <small>{t.description}</small>}
      </span>
      <span className="amount">
        <b className={t.direction === 'CREDIT' ? 'positive' : ''}>{amount(t)}</b>
        {dated && (
          <small>
            {new Date(t.occurredAt).toLocaleDateString('ru-RU', {
              day: 'numeric',
              month: 'short',
              timeZone: 'UTC',
            })}
          </small>
        )}
      </span>
    </button>
  )
}
export function Recent({ top }: { top: Dashboard['topExpenses'] }) {
  const { month, transactions, open } = useNavigation()
  const query = useResource<Page<Transaction>>('/transactions?month=' + month + '&limit=4')
  const [largest, setLargest] = useState(false)
  return (
    <section className="card recent">
      <div className="between section-heading">
        <h2>Операции</h2>
        <button className="link" onClick={() => transactions()}>
          Все операции
          <ChevronRight />
        </button>
      </div>
      <div className="recent-actions">
        <div className="switch">
          <button aria-pressed={!largest} onClick={() => setLargest(false)}>
            Последние
          </button>
          <button aria-pressed={largest} onClick={() => setLargest(true)}>
            Крупные расходы
          </button>
        </div>
        <button
          className="icon subtle"
          aria-label="Добавить операцию"
          onClick={() => open({ kind: 'newTransaction' })}
        >
          <Plus size={20} />
        </button>
      </div>
      {largest ? (
        <div className="top-list">
          {top.length ? (
            top.map((t) => <TransactionRow key={t.id} t={t} dated />)
          ) : (
            <p className="empty">Нет расходов</p>
          )}
        </div>
      ) : (
        <Result query={query}>
          {({ items }) =>
            items.length ? (
              items.map((t) => <TransactionRow key={t.id} t={t} dated />)
            ) : (
              <p className="empty">Операций за этот месяц нет</p>
            )
          }
        </Result>
      )}
    </section>
  )
}
export function Transactions({ filter }: { filter: string }) {
  const { month } = useNavigation()
  const categories = useResource<Category[]>('/categories')
  const [category, setCategory] = useState(filter)
  const [direction, setDirection] = useState(filter ? 'DEBIT' : '')
  const query = usePages<Transaction>('/transactions?' + new URLSearchParams({ month }))
  return (
    <section className="card operations">
      <div className="filters">
        <div className="switch">
          {Object.entries({ '': 'Все', DEBIT: 'Расходы', CREDIT: 'Зачисления' }).map(([key, name]) => (
            <button
              key={key}
              aria-pressed={direction === key}
              onClick={() => {
                setDirection(key)
                if (key !== 'DEBIT') setCategory('')
              }}
            >
              {name}
            </button>
          ))}
        </div>
        {direction !== 'CREDIT' && (
          <Dropdown
            aria-label="Фильтр по категории"
            value={category}
            onChange={(e) => {
              setCategory(e.target.value)
              if (e.target.value) setDirection('DEBIT')
            }}
          >
            <option value="">Все категории</option>
            <option value="none">Без категории</option>
            {categories.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </Dropdown>
        )}
      </div>
      <Result query={query}>
        {({ pages }) => {
          const items = pages
            .flatMap((page) => page.items)
            .filter((transaction) => {
              if (direction && transaction.direction !== direction) return false
              if (category === 'none') return transaction.category === null
              return !category || transaction.category?.id === category
            })
          return (
            <>
              {items.length ? (
                items.map((t, i) => (
                  <div key={t.id}>
                    {t.occurredAt.slice(0, 10) !== items[i - 1]?.occurredAt.slice(0, 10) && (
                      <h3 className="day">{dateLabel(t.occurredAt)}</h3>
                    )}
                    <TransactionRow t={t} />
                  </div>
                ))
              ) : (
                <p className="empty">
                  {query.hasNextPage
                    ? 'В загруженных операциях совпадений нет'
                    : 'По этим условиям операций нет'}
                </p>
              )}
              <More query={query} />
            </>
          )
        }}
      </Result>
    </section>
  )
}
export function NewTransaction() {
  const { month, period, transactions, finish, open } = useNavigation()
  const today = isoDay()
  const [type, setType] = useState<'EXPENSE' | 'INCOME'>('EXPENSE')
  const [date, setDate] = useState(month < today.slice(0, 7) ? month + '-01' : today)
  const [description, setDescription] = useState('')
  const [value, setValue] = useState('')
  const [categoryId, setCategoryId] = useState('')
  const categories = useResource<Category[]>('/categories')
  const amountMinor = hundredths(value)
  const valid = date && date <= today && description.trim() && amountMinor > 0
  const save = useSave<Transaction>((transaction) => {
    period(date.slice(0, 7))
    transactions()
    finish('Операция добавлена')
    open({ kind: 'transaction', id: transaction.id })
  })

  return (
    <form
      className="stack"
      onSubmit={(event) => {
        event.preventDefault()
        if (!valid || save.isPending) return
        save.mutate({
          path: '/transactions',
          body: {
            type,
            date,
            description: description.trim(),
            amountMinor,
            categoryId: type === 'EXPENSE' ? categoryId || null : null,
          },
        })
      }}
    >
      <div className="switch operation-kind" role="group" aria-label="Тип операции">
        {(['EXPENSE', 'INCOME'] as const).map((kind) => (
          <button key={kind} type="button" aria-pressed={type === kind} onClick={() => setType(kind)}>
            {kindLabel[kind]}
          </button>
        ))}
      </div>
      <label>
        Сумма операции
        <Decimal label="Сумма операции" value={value} onChange={setValue} />
      </label>
      {value && !(amountMinor > 0) && (
        <p className="error">Введите положительную сумму с точностью до копейки.</p>
      )}
      <label>
        Название операции
        <input
          required
          maxLength={255}
          placeholder={type === 'EXPENSE' ? 'Например, обед' : 'Например, зарплата'}
          value={description}
          onChange={(event) => setDescription(event.target.value)}
        />
      </label>
      {type === 'EXPENSE' && (
        <label>
          Категория
          <Dropdown
            aria-label="Категория"
            value={categoryId}
            onChange={(event) => setCategoryId(event.target.value)}
          >
            <option value="">Без категории</option>
            {categories.data?.map((category) => (
              <option key={category.id} value={category.id}>
                {category.name}
              </option>
            ))}
          </Dropdown>
        </label>
      )}
      <label>
        Дата операции
        <input
          type="date"
          required
          min="0001-01-01"
          max={today}
          value={date}
          onChange={(event) => setDate(event.target.value)}
        />
      </label>
      <ErrorMessage error={save.error} />
      <button className="btn primary" disabled={!valid || save.isPending}>
        {save.isPending ? 'Сохраняем…' : 'Сохранить операцию'}
      </button>
    </form>
  )
}

export function TransactionDetail({ id }: { id: string }) {
  const query = useResource<Transaction>('/transactions/' + id)
  return <Result query={query}>{(t) => <TransactionForm key={t.version} t={t} />}</Result>
}
function TransactionForm({ t }: { t: Transaction }) {
  const { open, finish } = useNavigation()
  const query = useResource<Category[]>('/categories')
  const [categoryId, select] = useState(t.category?.id ?? '')
  const save = useSave(() => finish('Категория изменена'))
  return (
    <div className="stack">
      <div className="details">
        <Merchant name={title(t)} category={t.category?.name ?? ''} />
        <h3>{title(t)}</h3>
        <strong>{amount(t)}</strong>
        <small>{dateLabel(t.occurredAt, true)} UTC</small>
      </div>
      {t.description && t.description !== title(t) && <p>{t.description}</p>}
      {t.direction === 'DEBIT' ? (
        <Result query={query}>
          {(cats) => (
            <>
              <label>
                Категория
                <Dropdown
                  aria-label="Категория"
                  value={categoryId}
                  onChange={(e) => select(e.target.value)}
                >
                  <option value="" disabled>
                    Без категории
                  </option>
                  {cats.map((c) => (
                    <option value={c.id} key={c.id}>
                      {c.name}
                    </option>
                  ))}
                </Dropdown>
              </label>
              {categoryId && categoryId !== t.category?.id && (
                <button
                  className="btn primary"
                  disabled={save.isPending}
                  onClick={() =>
                    save.mutate({
                      path: '/transactions/' + t.id + '/category',
                      method: 'PUT',
                      body: { categoryId, version: t.version },
                    })
                  }
                >
                  Сохранить категорию
                </button>
              )}
            </>
          )}
        </Result>
      ) : (
        <p>{t.category?.name || 'Зачисление'}</p>
      )}
      <ErrorMessage error={save.error} />
      <button className="btn secondary" onClick={() => open({ kind: 'changes', id: t.id })}>
        <History />
        История операции
      </button>
    </div>
  )
}
export function Changes({ id }: { id?: string }) {
  const { open } = useNavigation()
  const query = usePages<ChangeSummary>(id ? '/transactions/' + id + '/history' : '/history')
  return (
    <Result query={query}>
      {({ pages }) =>
        pages[0].items.length ? (
          <>
            {pages
              .flatMap((p) => p.items)
              .map((item) => (
                <button
                  className="row"
                  key={item.id}
                  onClick={() => open({ kind: 'change', id: item.id })}
                >
                  <span className="badge subtle">
                    <History size={21} />
                  </span>
                  <span className="row-text">
                    <strong>Изменение категории</strong>
                    <small>{dateLabel(item.changedAt, true)} UTC</small>
                  </span>
                  <ChevronRight />
                </button>
              ))}
            <More query={query} />
          </>
        ) : (
          <div className="empty">Категории операций ещё не менялись</div>
        )
      }
    </Result>
  )
}
export function ChangeDetail({ id }: { id: string }) {
  const query = useResource<Change>('/history/' + id)
  const { open } = useNavigation()
  return (
    <Result query={query}>
      {(item) => (
        <div className="stack">
          <p className="muted">{dateLabel(item.changedAt, true)} UTC</p>
          <dl>
            <dt>Было</dt>
            <dd>{item.previousCategory?.name ?? 'Без категории'}</dd>
            <dt>Стало</dt>
            <dd>{item.newCategory?.name ?? 'Без категории'}</dd>
            <dt>Кто изменил</dt>
            <dd>{item.initiator.type === 'USER' ? 'Вы' : 'Система'}</dd>
          </dl>
          {item.objectUrl ? (
            <button
              className="btn secondary"
              onClick={() => open({ kind: 'transaction', id: item.transactionId })}
            >
              Открыть операцию
            </button>
          ) : (
            <p className="muted">Операция недоступна</p>
          )}
        </div>
      )}
    </Result>
  )
}
function noticeHeading(type: string) {
  if (type === 'LIMIT_100') return 'Лимит исчерпан'
  if (type === 'LIMIT_80') return 'Расходы близки к лимиту'
  return 'Уведомление'
}

export function Notices() {
  const query = usePages<NoticeSummary>('/notifications')
  const { open } = useNavigation()
  return (
    <section className="card notice-center" aria-label="Уведомления о лимитах">
      <Result query={query}>
        {({ pages }) =>
          pages[0].items.length ? (
            <div className="notice-list">
              {pages
                .flatMap((page) => page.items)
                .map((item) => (
                  <button
                    className="row"
                    key={item.id}
                    onClick={() => open({ kind: 'notice', id: item.id })}
                  >
                    <span
                      className={
                        'badge ' + (item.type === 'LIMIT_100' ? 'notice-danger' : 'notice-warning')
                      }
                    >
                      <Bell size={20} />
                    </span>
                    <span className="row-text">
                      <strong>{noticeHeading(item.type)}</strong>
                      <span>{item.text}</span>
                      <small>{dateLabel(item.createdAt, true)} UTC</small>
                    </span>
                    <ChevronRight className="muted" size={18} />
                  </button>
                ))}
              <More query={query} />
            </div>
          ) : (
            <div className="empty">
              <Bell size={26} />
              <h3>Уведомлений пока нет</h3>
              <p>Здесь появятся предупреждения о лимитах расходов.</p>
            </div>
          )
        }
      </Result>
    </section>
  )
}
export function NoticeDetail({ id }: { id: string }) {
  const query = useResource<Notice>('/notifications/' + id)
  const { transactions, period } = useNavigation()
  return (
    <Result query={query}>
      {(item) => (
        <div className="stack">
          <h3>{noticeHeading(item.type)}</h3>
          <p>{item.text}</p>
          <p className="muted">
            {monthName(item.month)} · {dateLabel(item.createdAt, true)} UTC
          </p>
          <div>
            Потрачено {rub(item.spentMinor)} из {rub(item.limitMinor)}
            <Progress value={(item.spentMinor / item.limitMinor) * 100} />
          </div>
          {item.objectUrl && (
            <button
              className="btn secondary"
              onClick={() => {
                period(item.month)
                transactions(item.category.id)
              }}
            >
              Операции в категории
            </button>
          )}
        </div>
      )}
    </Result>
  )
}
