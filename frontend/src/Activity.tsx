import { useState } from 'react'
import { Bell, ChevronRight, History } from 'lucide-react'
import { usePages, useResource, useSave } from './api'
import { dateLabel, money, monthName, rub } from './format'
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
import { ErrorMessage, Merchant, More, Progress, Result } from './ui'

const kindLabel = { EXPENSE: 'Расход', INCOME: 'Доход', TRANSFER: 'Перевод' }
function title(t: Transaction) {
  return t.merchantName || t.description || kindLabel[t.type]
}
function amount(t: Transaction) {
  return (t.type === 'EXPENSE' ? '−' : t.type === 'INCOME' ? '+' : '') + money(t.amount, t.currency)
}
function TransactionRow({ t, dated = false }: { t: Transaction; dated?: boolean }) {
  const { open } = useNavigation()
  return (
    <button className="row" onClick={() => open({ kind: 'transaction', id: t.id })}>
      <Merchant name={title(t)} category={t.categoryName || ''} />
      <span className="row-text">
        <strong>{title(t)}</strong>
        <small>{t.categoryName || (t.type === 'EXPENSE' ? 'Без категории' : kindLabel[t.type])}</small>
      </span>
      <span className="amount">
        <b className={t.type === 'INCOME' ? 'positive' : ''}>{amount(t)}</b>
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
      <div className="switch">
        <button aria-pressed={!largest} onClick={() => setLargest(false)}>
          Последние
        </button>
        <button aria-pressed={largest} onClick={() => setLargest(true)}>
          Крупные расходы
        </button>
      </div>
      {largest ? (
        <div className="top-list">
          {top.length ? (
            top.map((t) => (
              <button className="row" key={t.id} onClick={() => open({ kind: 'transaction', id: t.id })}>
                <Merchant name={t.merchant || t.description} category={t.category?.name || ''} />
                <span className="row-text">
                  <strong>{t.merchant || t.description || 'Расход'}</strong>
                  <small>{t.category?.name || 'Без категории'}</small>
                </span>
                <b>−{rub(t.amountMinor)}</b>
              </button>
            ))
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
  const [type, setType] = useState(filter ? 'EXPENSE' : '')
  const params = new URLSearchParams({ month })
  if (type) params.set('type', type)
  if (category && category !== 'none') params.set('categoryId', category)
  const query = usePages<Transaction>('/transactions?' + params)
  return (
    <section className="card operations">
      <div className="filters">
        <div className="switch">
          {Object.entries({ '': 'Все', EXPENSE: 'Расходы', INCOME: 'Доходы', TRANSFER: 'Переводы' }).map(
            ([key, name]) => (
              <button
                key={key}
                aria-pressed={type === key}
                onClick={() => {
                  setType(key)
                  if (key !== 'EXPENSE') setCategory('')
                }}
              >
                {name}
              </button>
            ),
          )}
        </div>
        {(!type || type === 'EXPENSE') && (
          <select
            aria-label="Фильтр по категории"
            value={category}
            onChange={(e) => {
              setCategory(e.target.value)
              if (e.target.value) setType('EXPENSE')
            }}
          >
            <option value="">Все категории</option>
            <option value="none">Без категории</option>
            {categories.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        )}
      </div>
      <Result query={query}>
        {({ pages }) => {
          const items = pages.flatMap((p) => p.items).filter((t) => category !== 'none' || !t.categoryId)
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
                    ? 'На этой странице нет подходящих операций'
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
export function TransactionDetail({ id }: { id: string }) {
  const query = useResource<Transaction>('/transactions/' + id)
  return <Result query={query}>{(t) => <TransactionForm key={t.version} t={t} />}</Result>
}
function TransactionForm({ t }: { t: Transaction }) {
  const { open, finish } = useNavigation()
  const query = useResource<Category[]>('/categories')
  const [categoryId, select] = useState(t.categoryId ?? '')
  const save = useSave(() => finish('Категория изменена'))
  return (
    <div className="stack">
      <div className="details">
        <Merchant name={title(t)} category={t.categoryName ?? ''} />
        <h3>{title(t)}</h3>
        <strong>{amount(t)}</strong>
        <small>{dateLabel(t.occurredAt, true)} UTC</small>
      </div>
      {t.description && t.description !== title(t) && <p>{t.description}</p>}
      {t.type === 'EXPENSE' ? (
        <Result query={query}>
          {(cats) => (
            <>
              <label>
                Категория
                <select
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
                </select>
              </label>
              {categoryId && categoryId !== t.categoryId && (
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
        <p>{t.categoryName || kindLabel[t.type]}</p>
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
export function Notices() {
  const query = usePages<NoticeSummary>('/notifications')
  const { open } = useNavigation()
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
                  onClick={() => open({ kind: 'notice', id: item.id })}
                >
                  <span className="badge primary">
                    <Bell size={20} />
                  </span>
                  <span className="row-text">
                    {item.text}
                    <small>{dateLabel(item.createdAt, true)} UTC</small>
                  </span>
                  <ChevronRight />
                </button>
              ))}
            <More query={query} />
          </>
        ) : (
          <div className="empty">
            Здесь появятся уведомления, когда расходы достигнут 80% или 100% лимита.
          </div>
        )
      }
    </Result>
  )
}
export function NoticeDetail({ id }: { id: string }) {
  const query = useResource<Notice>('/notifications/' + id)
  const { transactions, period } = useNavigation()
  return (
    <Result query={query}>
      {(item) => (
        <div className="stack">
          <h3>{item.text}</h3>
          <p>{monthName(item.month)}</p>
          <div>
            Потрачено {rub(item.spentMinor)} из {rub(item.limitMinor)}
            <Progress value={(item.spentMinor / item.limitMinor) * 100} />
          </div>
          <button
            className="btn secondary"
            onClick={() => {
              period(item.month)
              transactions(item.category.id)
            }}
          >
            Операции в категории
          </button>
        </div>
      )}
    </Result>
  )
}
