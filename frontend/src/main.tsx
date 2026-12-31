import { APP_EVENTS, INTERVAL_MS } from './constants'
import { Component, lazy, StrictMode, Suspense, useEffect, useRef, useState, type ReactNode } from 'react'
import { createRoot } from 'react-dom/client'
import { Check, ChevronDown, Heart, LoaderCircle, ShoppingBag, Sparkles, Shirt } from 'lucide-react'
import '@fontsource-variable/manrope'
import { Brand, Login, roleName } from './Account'
import {
  api,
  createPurchaseWriter,
  updatePurchase,
  load,
  message,
  session,
  type Account,
  type Config,
  type Item,
  type Look,
  type Product,
  type Wardrobe,
} from './api'
import { Closet } from './Closet'
import { DownloadApp } from './DownloadApp'
import { useConnection, Network, ConnectionNotice } from './Network'
import { Catalog } from './common'
import { Purchases, Saved, Stylist } from './Looks'
import './styles.css'
const Administration = lazy(() => import('./Administration'))
const Categories = lazy(() => import('./Categories'))
const Editor = lazy(() => import('./Editor'))

class Boundary extends Component<{ children: ReactNode }, { error: boolean }> {
  state = { error: false }
  static getDerivedStateFromError() {
    return { error: true }
  }
  render() {
    return this.state.error ? <Retry error="Не удалось показать страницу." /> : this.props.children
  }
}
function Retry({ error }: { error: string }) {
  return (
    <div className="empty">
      <p role="alert">{error}</p>
      <button className="btn dark" onClick={() => location.reload()}>
        Попробовать снова
      </button>
    </div>
  )
}
type Tab = 'closet' | 'looks' | 'shop'
type Modal = { type: 'editor'; item?: Item } | { type: 'stylist'; look?: Look } | null
const tabs = [
  ['closet', 'Гардероб', Shirt],
  ['looks', 'Образы', Sparkles],
  ['shop', 'Покупки', ShoppingBag],
] as const

function Access() {
  const [registration, allowRegistration] = useState(false)
  const [user, setUser] = useState<Account | null>()
  const [error, fail] = useState('')
  useEffect(() => {
    let active = true
    const refresh = () => {
      session()
        .then((next) => {
          if (active) {
            setUser(next.account)
            allowRegistration(next.registration)
          }
        })
        .catch((e) => {
          if (active) fail(message(e))
        })
    }
    const expired = () => {
      setUser(undefined)
      refresh()
    }
    const changed = (event: StorageEvent) => {
      if (event.key === 'account-change') expired()
    }
    refresh()
    window.addEventListener(APP_EVENTS.sessionExpired, expired)
    window.addEventListener('storage', changed)
    return () => {
      active = false
      window.removeEventListener(APP_EVENTS.sessionExpired, expired)
      window.removeEventListener('storage', changed)
    }
  }, [])
  if (error) return <Retry error={error} />
  if (user === undefined)
    return (
      <div className="empty">
        <LoaderCircle className="spin" />
        Открываем гардероб…
      </div>
    )
  if (!user)
    return (
      <Login
        registration={registration}
        enter={(next) => {
          setUser(next)
          localStorage.setItem('account-change', String(Date.now()))
        }}
      />
    )
  return (
    <App
      key={user.id}
      user={user}
      logout={async () => {
        await api('auth/logout', 'POST')
        localStorage.setItem('account-change', String(Date.now()))
        setUser(undefined)
        try {
          const result = await session()
          allowRegistration(result.registration)
          setUser(result.account)
        } catch (e) {
          fail(message(e))
        }
      }}
    />
  )
}

function App({ user, logout }: { user: Account; logout: () => Promise<void> }) {
  const [city, rememberCity] = useState('')
  const [panel, setPanel] = useState<'admin' | 'categories' | null>(null)
  const connection = useConnection()
  const [remembered, setRemembered] = useState<import('./api').Weather>()

  const modeKey = 'mode:' + user.id
  const [cfg, configure] = useState<Config>()
  const [data, setData] = useState<Wardrobe>()
  const [purchaseWriter] = useState(createPurchaseWriter)
  const demo = data?.demo ?? true
  const [tab, setTab] = useState<Tab>('closet')
  const [fav, favorites] = useState(false)
  const [modal, open] = useState<Modal>(null)
  const [error, fail] = useState('')
  const [toast, tell] = useState('')
  const [resetKey, reset] = useState(0)
  const profile = useRef<HTMLDetailsElement>(null)
  const latest = useRef(0)
  useEffect(() => {
    let active = true
    api<Config>('config')
      .then(async (config) => {
        const stored = localStorage.getItem(modeKey)
        const demo = stored === null ? !config.hasPersonal : stored === 'demo'
        const wardrobe = await load(demo)
        if (active) {
          configure(config)
          setData(wardrobe)
        }
      })
      .catch((e) => {
        if (active) fail(message(e))
      })
    function dismiss(e: Event) {
      if (profile.current && !profile.current.contains(e.target as Node)) profile.current.open = false
    }
    function key(e: KeyboardEvent) {
      if (e.key === 'Escape' && profile.current) profile.current.open = false
    }
    document.addEventListener('pointerdown', dismiss)
    document.addEventListener('keydown', key)
    return () => {
      active = false
      document.removeEventListener('pointerdown', dismiss)
      document.removeEventListener('keydown', key)
    }
  }, [])
  useEffect(() => {
    // Pick up administrator defaults and changes from a second device between edits.
    if (!cfg || !data || panel || modal || connection === 'server') return
    let active = true
    async function sync() {
      if (document.hidden) return
      try {
        const next = await api<Config>('config')
        if (!active || !cfg) return
        if (
          next.revision !== cfg.revision ||
          next.folderVersion !== cfg.folderVersion ||
          next.normal?.date !== cfg.normal?.date
        ) {
          const updated = await load(demo)
          if (!active) return
          configure(next)
          setData(updated)
          if (cfg.city !== next.city || next.normal?.date !== cfg.normal?.date) setRemembered(undefined)
          reset((k) => k + 1)
        }
      } catch {
        /* The shared network indicator reports lost connections. */
      }
    }
    const timer = setInterval(sync, INTERVAL_MS.catalog)
    document.addEventListener('visibilitychange', sync)
    return () => {
      active = false
      clearInterval(timer)
      document.removeEventListener('visibilitychange', sync)
    }
  }, [cfg, data, panel, modal, demo, connection])
  useEffect(() => {
    if (!toast) return
    const id = setTimeout(() => tell(''), INTERVAL_MS.notice)
    return () => clearTimeout(id)
  }, [toast])
  if (error) return <Retry error={error} />
  if (!data || !cfg)
    return (
      <div className="empty">
        <LoaderCircle className="spin" />
        Загружаем гардероб…
      </div>
    )

  function navigate(to: Tab, favorite = false) {
    setTab(to)
    favorites(favorite)
    window.scrollTo(0, 0)
  }
  async function refresh(next = demo) {
    const sequence = ++latest.current
    const updated = await load(next)
    if (sequence !== latest.current) return
    setData(updated)
  }
  async function switchTo(next: boolean) {
    if (profile.current) profile.current.open = false
    try {
      await refresh(next)
      localStorage.setItem(modeKey, next ? 'demo' : 'personal')
      navigate('closet')
    } catch (e) {
      tell(message(e))
    }
  }
  async function favorite(item: Item) {
    try {
      const changed = await api<Item>('items/' + item.id + '/favorite?value=' + !item.favorite, 'PUT')
      updateCurrent((old) => ({ ...old, items: old.items.map((i) => (i.id === changed.id ? changed : i)) }))
    } catch (e) {
      tell(message(e))
    }
  }
  // Запоздалый результат записи не должен попасть в другой режим гардероба.
  function updateCurrent(update: (current: Wardrobe) => Wardrobe) {
    setData((current) => current?.demo === demo ? update(current) : current)
  }
  async function order(p: Product, bought: boolean) {
    try {
      const purchase = await purchaseWriter.save(p.id, demo, bought, p.style, p.air)
      updateCurrent((current) => ({
        ...current,
        purchases: updatePurchase(current.purchases, purchase),
      }))
    } catch (e) {
      if (modal) throw e
      tell(message(e))
    }
  }
  async function discard(id: number) {
    try {
      await purchaseWriter.remove(id)
      updateCurrent((current) => ({
        ...current,
        purchases: current.purchases.filter((row) => row.id !== id),
      }))
    } catch (e) {
      tell(message(e))
    }
  }
  async function applySettings() {
    const config = await api<Config>('config')
    if (config.city !== cfg?.city || config.revision !== cfg?.revision) {
      rememberCity('')
      setRemembered(undefined)
    }
    configure(config)
    reset((k) => k + 1)
    await refresh()
  }
  const generate = () => open({ type: 'stylist' })
  const edit = (item?: Item) => open({ type: 'editor', item })
  const close = () => open(null)
  const actions = { purchases: data.purchases, order }

  return (
    <Network.Provider value={{ connection, remembered, setRemembered }}>
      <Catalog.Provider value={cfg}>
        <header>
          <div className="container bar">
            <Brand home={() => navigate('closet')} />
            <nav aria-label="Разделы">
              {tabs.map(([id, text, Icon]) => (
                <button key={id} aria-current={tab === id ? 'page' : undefined} onClick={() => navigate(id)}>
                  <Icon />
                  {text}
                </button>
              ))}
            </nav>
            <div className="row account">
              <DownloadApp />
              <button
                className="icon heart"
                aria-label="Избранное"
                aria-pressed={fav}
                onClick={() => navigate('closet', !fav)}
              >
                <Heart />
              </button>
              <details ref={profile}>
                <summary aria-label="Выбрать гардероб">
                  <span className="avatar">A</span>
                  <span>{demo ? 'Демо' : 'Личный'}</span>
                  <ChevronDown size={16} />
                </summary>
                <div className="menu">
                  <strong className="accountName">
                    {user.login}
                    <small>{roleName(user.role)}</small>
                  </strong>
                  {[false, true].map((value) => (
                    <button key={String(value)} onClick={() => switchTo(value)}>
                      {value ? 'Демо-гардероб' : 'Личный гардероб'}
                      {value === demo && <Check size={18} />}
                    </button>
                  ))}
                  <button
                    onClick={() => {
                      if (profile.current) profile.current.open = false
                      setPanel('categories')
                    }}
                  >
                    Мои категории
                  </button>
                  {user.role === 'ADMIN' && (
                    <button
                      onClick={() => {
                        if (profile.current) profile.current.open = false
                        setPanel('admin')
                      }}
                    >
                      Администрирование
                    </button>
                  )}
                  <button onClick={() => void logout().catch((e) => tell(message(e)))}>Выйти</button>
                </div>
              </details>
            </div>
          </div>
          <ConnectionNotice />
        </header>
        <main className="container">
          {tab === 'closet' ? (
            <Closet
              key={String(demo) + resetKey}
              items={data.items}
              fav={fav}
              clearFav={() => favorites(false)}
              generate={generate}
              edit={edit}
              toggle={favorite}
            />
          ) : tab === 'looks' ? (
            <Saved looks={data.looks} generate={generate} open={(look) => open({ type: 'stylist', look })} />
          ) : (
            <Purchases {...actions} generate={generate} remove={discard} />
          )}
        </main>

        <Suspense fallback={<div className="toast">Загрузка…</div>}>
          {panel === 'admin' && user.role === 'ADMIN' && (
            <Administration me={user} close={() => setPanel(null)} changed={applySettings} />
          )}
          {panel === 'categories' && <Categories close={() => setPanel(null)} changed={applySettings} />}
          {modal?.type === 'editor' && (
            <Editor
              item={modal.item}
              demo={demo}
              close={close}
              changed={async (remove, count) => {
                if (!modal.item) {
                  await refresh(false)
                  localStorage.setItem(modeKey, 'personal')
                  reset((k) => k + 1)
                  navigate('closet')
                } else {
                  await refresh()
                  if (!remove) reset((k) => k + 1)
                }
                close()
                tell(
                  remove
                    ? 'Вещь удалена'
                    : modal.item
                      ? 'Изменения сохранены'
                      : count > 1
                        ? 'Добавлено в личный гардероб · ' + count
                        : 'Вещь добавлена в личный гардероб',
                )
              }}
            />
          )}
          {modal?.type === 'stylist' && (
            <Stylist
              city={city}
              rememberCity={rememberCity}
              {...actions}
              demo={demo}
              close={close}
              saved={modal.look}
              changeLooks={(update) => updateCurrent((current) => ({ ...current, looks: update(current.looks) }))}
              add={() => edit()}
            />
          )}
        </Suspense>
        {toast && (
          <div className="toast" role="status">
            {toast}
          </div>
        )}
      </Catalog.Provider>
    </Network.Provider>
  )
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Boundary>
      <Access />
    </Boundary>
  </StrictMode>,
)
