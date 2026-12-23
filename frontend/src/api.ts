import { useInfiniteQuery, useQuery, useQueryClient, useMutation } from '@tanstack/react-query'
import { useRef } from 'react'
import type { Page } from './types'

export type Session = { token: string; login: string; expires: number }
const sessionKey = 'budget.session'
export function readSession(): Session | null {
  const raw = sessionStorage.getItem(sessionKey)
  if (!raw) return null
  try {
    const session: Session = JSON.parse(raw)
    if (session?.token && session.expires > Date.now()) return session
  } catch {
    /* A stale or corrupted session must not block sign-in. */
  }
  sessionStorage.removeItem(sessionKey)
  return null
}
export function saveSession(session: Session | null) {
  if (session) sessionStorage.setItem(sessionKey, JSON.stringify(session))
  else {
    sessionStorage.removeItem(sessionKey)
    sessionStorage.removeItem('budget.seen')
  }
}

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message)
  }
}
type Command = { path: string; body: object; method?: 'PUT' | 'POST'; key?: string }

async function request<T>(path: string, options?: Command, signal?: AbortSignal): Promise<T> {
  const isLogin = path === '/auth/login'
  const isRegistration = path === '/auth/register'
  const publicAuth = isLogin || isRegistration
  const session = publicAuth ? null : readSession()
  const headers = new Headers()
  if (session) headers.set('Authorization', 'Bearer ' + session.token)
  if (options) headers.set('Content-Type', 'application/json')
  if (options?.key) headers.set('Idempotency-Key', options.key)
  let response: Response
  try {
    response = await fetch('/v1' + path, {
      headers,
      method: options?.method ?? (options ? 'POST' : 'GET'),
      body: options ? JSON.stringify(options.body) : undefined,
      signal: signal
        ? AbortSignal.any([signal, AbortSignal.timeout(20000)])
        : AbortSignal.timeout(20000),
    })
  } catch (error) {
    if (signal?.aborted) throw error
    throw new ApiError(
      0,
      options
        ? 'Не удалось подтвердить действие. Проверьте данные перед повтором.'
        : 'Нет связи с сервером. Проверьте подключение.',
    )
  }
  if (!response.ok) {
    if (response.status === 401) {
      if (!publicAuth && readSession()?.token === session?.token) {
        window.dispatchEvent(new Event('sessionexpired'))
      }
      const message = isLogin
        ? 'Неверная почта или пароль'
        : isRegistration
          ? 'Регистрация сейчас недоступна'
          : 'Войдите заново'
      throw new ApiError(401, message)
    }
    if (response.status === 429) {
      const seconds = Number(response.headers.get('Retry-After'))
      const message =
        seconds > 0
          ? 'Слишком много попыток. Повторите через ' + seconds + ' сек.'
          : 'Слишком много попыток. Повторите чуть позже.'
      throw new ApiError(429, message)
    }
    const messages: Record<number, string> = {
      400: 'Проверьте введённые данные',
      403: 'Нет доступа',
      404: 'Запись не найдена',
      409: 'Данные изменились. Откройте форму заново.',
      410: 'Список устарел. Обновите страницу.',
      422: 'Проверьте сумму и доступный остаток',
    }
    const problem = await response.json().catch(() => null)
    const message = problem?.detail || problem?.message
    throw new ApiError(
      response.status,
      response.status < 500 && typeof message === 'string' && /[а-яё]/i.test(message)
        ? message
        : (messages[response.status] ?? 'Сервис временно недоступен. Попробуйте позже.'),
    )
  }
  return response.json()
}

type AuthResponse = { accessToken: string; expiresInSeconds: number }

function sessionFrom(data: AuthResponse, email: string): Session {
  return { token: data.accessToken, login: email, expires: Date.now() + data.expiresInSeconds * 1000 }
}

export async function login(email: string, password: string): Promise<Session> {
  const path = '/auth/login'
  const data = await request<AuthResponse>(path, { path, body: { login: email, password } })
  return sessionFrom(data, email)
}

export async function register(email: string, password: string): Promise<Session> {
  const path = '/auth/register'
  const data = await request<AuthResponse>(path, { path, body: { email, password } })
  return sessionFrom(data, email)
}

export function useResource<T>(path: string) {
  return useQuery({ queryKey: [path], queryFn: ({ signal }) => request<T>(path, undefined, signal) })
}
export function usePages<T>(path: string) {
  const client = useQueryClient()
  const queryKey = ['pages', path]
  const query = useInfiniteQuery({
    queryKey,
    initialPageParam: '',
    queryFn: ({ pageParam, signal }) => {
      const query = new URLSearchParams({ limit: '20' })
      if (pageParam) query.set('cursor', pageParam)
      return request<Page<T>>(path + (path.includes('?') ? '&' : '?') + query, undefined, signal)
    },
    getNextPageParam: (page) => page.nextCursor,
  })
  return { ...query, restart: () => client.resetQueries({ queryKey, exact: true }) }
}

// Keep the same key for a retry of the same form after an uncertain outcome.
export function useSave<T = unknown>(done: (saved: T) => void) {
  const client = useQueryClient()
  const attempt = useRef<{ data: string; key: string } | null>(null)
  return useMutation({
    mutationFn: async (command: Command) => {
      if (command.method === 'PUT') return request<T>(command.path, command)
      const data = JSON.stringify(command)
      if (attempt.current?.data !== data)
        attempt.current = {
          data,
          key: Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) =>
            byte.toString(16).padStart(2, '0'),
          ).join(''),
        }
      return request<T>(command.path, { ...command, key: attempt.current.key })
    },
    onSuccess: (saved) => {
      attempt.current = null
      void client.invalidateQueries()
      done(saved)
    },
    onError: () => {
      void client.invalidateQueries()
    },
  })
}
