import { useEffect, useRef, type ReactNode, type SelectHTMLAttributes } from 'react'
import { ApiError } from './api'
import {
  ChevronLeft,
  ChevronDown,
  X,
  ArrowUpRight,
  BusFront,
  Clapperboard,
  Coffee,
  HeartPulse,
  House,
  ShoppingBag,
  ShoppingCart,
  Smartphone,
  Tag,
  Utensils,
  Wallet,
  type LucideIcon,
} from 'lucide-react'

export function Brand() {
  return <span className="brand">Умный бюджет</span>
}

export function Dropdown(props: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <span className="dropdown">
      <select {...props} />
      <ChevronDown size={18} aria-hidden="true" />
    </span>
  )
}
export function Sheet({
  title,
  close,
  back,
  children,
}: {
  title: string
  close: () => void
  back?: () => void
  children: ReactNode
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const el = dialog.current!
    el.showModal()
    return () => el.close()
  }, [])
  return (
    <dialog
      ref={dialog}
      aria-labelledby="dialog-title"
      onCancel={close}
      onClick={(e) => {
        if (e.target === e.currentTarget) close()
      }}
    >
      <div className="sheet">
        <div className="sheet-title">
          {back && (
            <button className="icon" aria-label="Назад" onClick={back}>
              <ChevronLeft />
            </button>
          )}
          <h2 id="dialog-title">{title}</h2>
          <button className="icon subtle" onClick={close} aria-label="Закрыть">
            <X size={20} />
          </button>
        </div>
        {children}
      </div>
    </dialog>
  )
}
export function ErrorMessage({ error }: { error: Error | null }) {
  return error ? (
    <p className="error" role="alert">
      {error.message}
    </p>
  ) : null
}
type QueryState<T> = { data: T | undefined; error: Error | null; refetch: () => unknown }
export function Result<T>({
  query,
  children,
}: {
  query: QueryState<T>
  children: (data: T) => ReactNode
}) {
  if (query.data !== undefined) return children(query.data)
  if (query.error)
    return (
      <div className="empty">
        <ErrorMessage error={query.error} />
        <button className="link" onClick={() => query.refetch()}>
          Повторить
        </button>
      </div>
    )
  return <div className="loading" role="status" aria-label="Загружаем данные" />
}
export function More({
  query,
}: {
  query: {
    hasNextPage: boolean
    isFetchingNextPage: boolean
    isFetchNextPageError: boolean
    fetchNextPage: () => unknown
    error: Error | null
    restart: () => unknown
  }
}) {
  if (!query.hasNextPage) return null
  const expired =
    query.isFetchNextPageError && query.error instanceof ApiError && query.error.status === 410
  return (
    <button
      className="btn secondary wide"
      onClick={() => (expired ? query.restart() : query.fetchNextPage())}
      disabled={query.isFetchingNextPage}
    >
      {query.isFetchingNextPage
        ? 'Загружаем…'
        : expired
          ? 'Список устарел. Обновить'
          : query.isFetchNextPageError
            ? 'Не удалось загрузить. Повторить'
            : 'Показать ещё'}
    </button>
  )
}
export function Decimal({
  value,
  onChange,
  label,
  suffix = '₽',
  placeholder = '0',
}: {
  value: string
  onChange: (s: string) => void
  label: string
  suffix?: string
  placeholder?: string
}) {
  return (
    <div className="decimal">
      <input
        type="text"
        aria-label={label}
        inputMode="decimal"
        placeholder={placeholder}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        maxLength={18}
      />
      <span>{suffix}</span>
    </div>
  )
}
export function Progress({ value, color }: { value: number; color?: string }) {
  return (
    <div className="track">
      <div style={{ width: Math.min(100, Math.max(0, value)) + '%', backgroundColor: color }} />
    </div>
  )
}
const categories: [RegExp, LucideIcon, string][] = [
  [/продукт|супермарк|grocer/i, ShoppingCart, '#4284fa'],
  [/кафе|рестор|еда/i, Utensils, '#ff8951'],
  [/трансп|такси|transport/i, BusFront, '#20ba96'],
  [/покуп|одежд|шоп/i, ShoppingBag, '#966cf5'],
  [/развлеч|досуг|кино/i, Clapperboard, '#f15c86'],
  [/дом|жиль|аренд/i, House, '#ecac12'],
  [/здоров|аптек/i, HeartPulse, '#0daec6'],
  [/связь|телефон/i, Smartphone, '#6372c3'],
  [/кофе/i, Coffee, '#ba8459'],
  [/доход|зарплат/i, Wallet, '#13a46a'],
]
export function categoryStyle(name: string) {
  const match = categories.find(([pattern]) => pattern.test(name))
  return { Icon: match?.[1] ?? Tag, color: match?.[2] ?? '#8c98ab' }
}
export function CategoryIcon({ name }: { name: string }) {
  const { Icon, color } = categoryStyle(name)
  return (
    <span className="badge" style={{ color, backgroundColor: color + '1a' }}>
      <Icon size={21} />
    </span>
  )
}
export function Merchant({ name, category }: { name: string; category: string }) {
  const mark = /пятёрочка|пятерочка/i.test(name)
    ? ['5', '#ed2939']
    : /яндекс go|яндекс такси/i.test(name)
      ? ['Go', '#ffcf00', '#171719']
      : /ozon/i.test(name)
        ? ['Ozon', '#1465ff']
        : /вкусвилл/i.test(name)
          ? ['ВВ', '#1ab65c']
          : /магнит/i.test(name)
            ? ['М', '#ec2535']
            : null
  if (mark)
    return (
      <span
        aria-hidden
        className="badge merchant"
        style={{
          backgroundColor: mark[1],
          color: mark[2] || 'white',
          fontSize: mark[0].length > 2 ? 14 : 20,
        }}
      >
        {mark[0]}
      </span>
    )
  if (category) return <CategoryIcon name={category} />
  return (
    <span className="badge subtle">
      <ArrowUpRight />
    </span>
  )
}
