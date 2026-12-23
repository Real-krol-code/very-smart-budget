import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { Eye, EyeOff } from 'lucide-react'
import { login, register, type Session } from './api'
import { Brand, ErrorMessage } from './ui'

export function AuthScreen({ start, expired }: { start: (session: Session) => void; expired: boolean }) {
  const [creating, setCreating] = useState(false)
  const [visible, setVisible] = useState(false)
  const [email, setEmail] = useState('')
  const [registrationError, setRegistrationError] = useState<Error | null>(null)
  const auth = useMutation({
    mutationFn: ({
      email,
      password,
      creating,
    }: {
      email: string
      password: string
      creating: boolean
    }) => (creating ? register(email, password) : login(email, password)),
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
        key={String(creating)}
        onSubmit={(event) => {
          event.preventDefault()
          if (auth.isPending) return
          const form = new FormData(event.currentTarget)
          const password = String(form.get('password'))
          auth.reset()
          setRegistrationError(null)
          if (creating) {
            if (
              !password.trim() ||
              Array.from(password).length < 12 ||
              new TextEncoder().encode(password).length > 72
            ) {
              setRegistrationError(
                new Error('Пароль должен содержать минимум 12 символов и занимать не более 72 байт'),
              )
              return
            }
            if (password !== form.get('confirmation')) {
              setRegistrationError(new Error('Пароли не совпадают'))
              return
            }
          }
          auth.mutate({ email: email.trim().toLowerCase(), password, creating })
        }}
      >
        <h1>{creating ? 'Создать аккаунт' : 'Вход в бюджет'}</h1>
        {expired && !creating && <p className="muted">Сессия завершена. Войдите ещё раз.</p>}
        <label>
          Почта
          <input
            name="email"
            type="email"
            autoComplete="username"
            placeholder="mail@example.ru"
            required
            maxLength={320}
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
        </label>
        <label>
          Пароль
          <span className="password">
            <input
              type={visible ? 'text' : 'password'}
              name="password"
              autoComplete={creating ? 'new-password' : 'current-password'}
              aria-describedby={creating ? 'register-password-hint' : undefined}
              required
              minLength={creating ? 12 : undefined}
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
          {creating && <small id="register-password-hint">Минимум 12 символов</small>}
        </label>
        {creating && (
          <label>
            Повторите пароль
            <input
              name="confirmation"
              type={visible ? 'text' : 'password'}
              required
              autoComplete="new-password"
            />
          </label>
        )}
        <ErrorMessage error={registrationError ?? auth.error} />
        <button className="btn primary" disabled={auth.isPending}>
          {creating
            ? auth.isPending
              ? 'Создаём аккаунт…'
              : 'Зарегистрироваться'
            : auth.isPending
              ? 'Входим…'
              : 'Войти'}
        </button>
        <button
          className="link auth-switch"
          type="button"
          disabled={auth.isPending}
          onClick={() => {
            auth.reset()
            setRegistrationError(null)
            setVisible(false)
            setCreating(!creating)
          }}
        >
          {creating ? 'Уже есть аккаунт? Войти' : 'Создать аккаунт'}
        </button>
      </form>
    </main>
  )
}
