import { LIMITS } from './constants'
import { useState, useEffect, type FormEvent } from 'react'
import { ArrowRight, Eye, EyeOff, Plus, UserRound, X } from 'lucide-react'
import { version } from '../package.json'
import { api, message, type Account } from './api'
import { Dialog } from './common'
import { DownloadApp } from './DownloadApp'

export function Brand({ home }: { home?: () => void }) {
  const wordmark = (
    <>
      <img alt="" src="/mark.svg" />À la Mode
    </>
  )
  return (
    <div className="brandBlock">
      {home ? (
        <button className="brand" onClick={home}>
          {wordmark}
        </button>
      ) : (
        <div className="brand">{wordmark}</div>
      )}
      <span className="appVersion" title="Версия приложения">
        v{version}
      </span>
    </div>
  )
}

function Credentials({
  action,
  submit,
}: {
  action: 'login' | 'register' | 'create'
  submit: (account: Account) => void
}) {
  const [visible, show] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const login = action === 'login'
  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    setError('')
    try {
      submit(await api<Account>(action === 'create' ? 'admin/users' : 'auth/' + action, 'POST', fields))
    } catch (e) {
      setError(message(e))
      setBusy(false)
    }
  }
  return (
    <form className="stack credentials" onSubmit={send}>
      <label>
        Логин
        <input
          autoComplete="username"
          name="login"
          autoCapitalize="none"
          spellCheck={false}
          minLength={3}
          maxLength={LIMITS.login}
          placeholder={login ? 'Ваш логин' : 'От 3 символов'}
          required
        />
      </label>
      <label>
        Пароль
        <span className="secretField">
          <input
            type={visible ? 'text' : 'password'}
            name="password"
            autoComplete={login ? 'current-password' : 'new-password'}
            minLength={login ? 1 : LIMITS.passwordMin}
            maxLength={LIMITS.passwordMax}
            required
            placeholder={login ? 'Введите пароль' : 'От ' + LIMITS.passwordMin + ' символов'}
          />
          <button
            type="button"
            className="icon"
            aria-label={visible ? 'Скрыть пароль' : 'Показать пароль'}
            onClick={() => show(!visible)}
          >
            {visible ? <EyeOff size={19} /> : <Eye size={19} />}
          </button>
        </span>
      </label>
      {error && <p role="alert">{error}</p>}
      <button className="btn dark" disabled={busy}>
        {busy
          ? 'Подождите…'
          : login
            ? 'Войти'
            : action === 'register'
              ? 'Зарегистрироваться'
              : 'Создать пользователя'}
        <ArrowRight size={18} />
      </button>
    </form>
  )
}

export function Login({ enter, registration }: { registration: boolean; enter: (user: Account) => void }) {
  const [register, toggle] = useState(false)
  return (
    <main className="welcome">
      <div className="signIn">
        <div className="welcomeTools">
          <Brand />
          <DownloadApp />
        </div>
        <section>
          <h1>{register ? 'Регистрация' : 'Вход в гардероб'}</h1>
          <p>
            {register
              ? 'Создайте аккаунт, чтобы добавить первые вещи.'
              : 'Ваши вещи, образы и список покупок.'}
          </p>
          <Credentials key={String(register)} action={register ? 'register' : 'login'} submit={enter} />
          {registration ? (
            <div className="authSwitch">
              {register ? 'Уже есть аккаунт?' : 'Нет аккаунта?'}{' '}
              <button className="link" onClick={() => toggle(!register)}>
                {register ? 'Войти' : 'Зарегистрироваться'}
              </button>
            </div>
          ) : (
            <p className="authSwitch">За новым аккаунтом обратитесь к администратору.</p>
          )}
        </section>
      </div>
      <div className="welcomeArt" aria-hidden="true" />
    </main>
  )
}

export const roleName = (role: Account['role']) => (role === 'ADMIN' ? 'Администратор' : 'Посетитель')

export function Users({ me, close, back }: { back: () => void; me: Account; close: () => void }) {
  const [users, setUsers] = useState<Account[]>([])
  const [adding, add] = useState(false)
  const [error, setError] = useState('')
  const [busy, save] = useState(false)
  const [notice, notify] = useState('')
  useEffect(() => {
    api<Account[]>('admin/users')
      .then(setUsers)
      .catch((e) => setError(message(e)))
  }, [])
  async function update(id: number, role: string) {
    setError('')
    save(true)
    notify('')
    try {
      const result = await api<Account>('admin/users/' + id + '/role', 'PUT', { role })
      setUsers((rows) => rows.map((row) => (row.id === id ? result : row)))
      notify(result.login + ' · ' + roleName(result.role))
    } catch (e) {
      setError(message(e))
    } finally {
      save(false)
    }
  }
  return (
    <Dialog wide close={close} back={back} title="Пользователи">
      <div className="row space userActions">
        <p>Новые пользователи получают роль «Посетитель».</p>
        <button
          className="btn"
          onClick={() => {
            add(!adding)
            notify('')
          }}
        >
          {adding ? <X /> : <Plus />}
          {adding ? 'Отмена' : 'Добавить'}
        </button>
      </div>
      {adding && (
        <Credentials
          action="create"
          submit={(user) => {
            setUsers((rows) => [...rows, user])
            add(false)
            notify('Создан аккаунт ' + user.login)
          }}
        />
      )}
      {error && <p role="alert">{error}</p>}
      {notice && (
        <p role="status" className="note">
          {notice}
        </p>
      )}
      <div className="users">
        {users.map((user) => (
          <div className="userRow" key={user.id}>
            <UserRound size={19} />
            <strong>
              {user.login}
              {user.id === me.id ? ' (вы)' : ''}
            </strong>
            {user.id === 1 || user.id === me.id ? (
              <span>{roleName(user.role)}</span>
            ) : (
              <select
                aria-label={'Роль для ' + user.login}
                value={user.role}
                disabled={busy}
                onChange={(e) => update(user.id, e.target.value)}
              >
                <option value="VISITOR">Посетитель</option>
                <option value="ADMIN">Администратор</option>
              </select>
            )}
          </div>
        ))}
      </div>
    </Dialog>
  )
}
