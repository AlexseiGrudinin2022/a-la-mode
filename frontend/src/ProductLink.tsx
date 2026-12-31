import { ArrowUpRight, Clock3, RotateCw, ShieldCheck } from 'lucide-react'
import { useEffect, useState } from 'react'
import { api, type Matches, type Product } from './api'

type Pause = NonNullable<Matches['pause']>

/** Таймер открывает кнопку. Запрос отправляется только по действию пользователя. */
function CatalogNotice({ shop, pause, retry }: { shop: string; pause: Pause; retry: () => void }) {
  const [ready, setReady] = useState(false)
  const { retryAt, verificationRequired } = pause
  useEffect(() => {
    let timer: number
    function update() {
      const remaining = retryAt - Date.now()
      setReady(remaining <= 0)
      if (remaining > 0) timer = window.setTimeout(update, Math.min(remaining, 86400000))
    }
    update()
    return () => window.clearTimeout(timer)
  }, [retryAt])

  const Icon = verificationRequired ? ShieldCheck : Clock3
  return (
    <div className="catalogNotice">
      <Icon aria-hidden size={18} />
      <div>
        <strong>{shop} {verificationRequired ? 'просит пройти проверку' : 'временно ограничил поиск'}</strong>
        <p>{verificationRequired
          ? 'Откройте поиск в магазине. Если появится проверка, пройдите её там. Результаты откроются в магазине.'
          : 'Пока можно поискать вещь на сайте магазина.'}</p>
        {ready ? (
          <button type="button" onClick={retry}><RotateCw aria-hidden size={14} /> Проверить снова</button>
        ) : (
          <small>Повторить поиск здесь можно после {new Date(retryAt).toLocaleString('ru', {
            day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', second: '2-digit',
          })}</small>
        )}
      </div>
    </div>
  )
}

/** Образ и резервная ссылка доступны сразу, даже когда магазин медленно отвечает. */
export function ProductLink({ p, bought = false }: { p: Product; bought?: boolean }) {
  const params = new URLSearchParams({ product: p.id })
  if (p.style) params.set('style', p.style)
  if (p.air) params.set('air', p.air)
  const endpoint = 'purchases/matches?' + params
  return (
    <div className="productInfo">
      <strong>{p.name}</strong>
      {p.reason && <p>{p.reason}</p>}
      {p.details && <span className="offerDetails">{p.details}</span>}
      {bought
        ? <SearchLink url={p.search} />
        : <StoreSearch key={endpoint + '|' + p.search} endpoint={endpoint} fallback={p.search} />}
    </div>
  )
}

function StoreSearch({ endpoint, fallback }: { endpoint: string; fallback: string }) {
  const [stores, setStores] = useState<string[]>([])
  const [selected, setSelected] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [result, setResult] = useState<Matches | null>()
  const shop = selected || result?.marketplace || stores[0]
  const choices = result?.choices.filter((choice) => safeShopUrl(choice.url, result.search)) ?? []
  const search = searchTarget(result, selected, stores[0], fallback)

  useEffect(() => {
    let active = true
    const store = selected ? '&' + new URLSearchParams({ store: selected }) : ''
    api<Matches>(endpoint + store).then(
      (data) => {
        if (!active) return
        if (!data || !Array.isArray(data.choices) || !matchesStore(data, selected, fallback)) {
          setResult(null)
          return
        }
        // Резервный адрес относится к первому магазину из исходного справочника.
        if (!selected) setStores(data.stores)
        setResult(data)
      },
      () => active && setResult(null),
    )
    return () => { active = false }
  }, [endpoint, selected, attempt, fallback])

  function retry() {
    setResult(undefined)
    setAttempt((n) => n + 1)
  }

  return (
    <>
      {stores.length > 1 && (
        <div className="storePicker" role="group" aria-label="Выбор магазина">
          {stores.map((name) => (
            <button type="button" key={name} aria-pressed={name === shop} onClick={() => {
              if (name === shop) return
              setResult(undefined)
              setSelected(name)
            }}>{name}</button>
          ))}
        </div>
      )}
      <div className="marketChoices" aria-live="polite">
        {result === undefined ? (
          <small>Ищем варианты{shop && ' · ' + shop}…</small>
        ) : result === null ? (
          <button type="button" className="link" onClick={retry}>
            Не удалось загрузить варианты{shop && ' · ' + shop}. Повторить
          </button>
        ) : result.pause ? (
          <CatalogNotice shop={shop} pause={result.pause} retry={retry} />
        ) : !choices.length ? (
          <small>Нет подтверждённых предложений. Откройте поиск и проверьте наличие.</small>
        ) : (
          <>
            <small>
              {result.neural ? 'Выбор нейросети' : 'Подбор по условиям'}
              {result.checkedAt && ' · ' + new Date(result.checkedAt).toLocaleTimeString('ru', {
                hour: '2-digit', minute: '2-digit',
              })}
            </small>
            {choices.map((item) => (
              <a key={item.url} href={item.url} target="_blank" rel="noopener noreferrer">
                {item.name}
                <b>
                  {item.price.toLocaleString('ru')} ₽
                  {item.rating != null && <small>★ {item.rating.toLocaleString('ru')}</small>}
                  <ArrowUpRight size={16} />
                </b>
              </a>
            ))}
          </>
        )}
      </div>
      {search && <SearchLink {...search} alternatives={choices.length > 0} />}
    </>
  )
}

/** В справочнике есть названия магазинов. Адрес основного магазина также известен из карточки вещи. */
export function matchesStore(
  data: Pick<Matches, 'stores' | 'marketplace' | 'search'>,
  selected: string,
  fallback: string,
) {
  const { stores, marketplace, search } = data
  return Array.isArray(stores) && stores.every((name) => typeof name === 'string' && name.trim())
    && stores.includes(marketplace)
    && marketplace === (selected || stores[0])
    && safeShopUrl(search, marketplace === stores[0] ? fallback : undefined)
}

/** При сбое второго магазина ссылка явно называет основной. Во время загрузки площадки не смешиваем. */
export function searchTarget(
  result: Pick<Matches, 'search' | 'marketplace'> | null | undefined,
  selected: string,
  primary: string | undefined,
  fallback: string,
) {
  if (result) return { url: result.search, shop: result.marketplace }
  if (result === undefined && selected && selected !== primary) return null
  return { url: fallback, shop: primary }
}

function SearchLink({ url, shop, alternatives }: { url: string; shop?: string; alternatives?: boolean }) {
  if (!safeShopUrl(url)) return null
  return (
    <div className="row links">
      <a href={url} target="_blank" rel="noopener noreferrer">
        {alternatives ? 'Найти аналоги' : shop ? 'Искать на ' + shop : 'Искать в магазине'} <ArrowUpRight size={15} />
      </a>
    </div>
  )
}

function shopOrigin(url: string) {
  try {
    const target = new URL(url)
    const direct = url.startsWith('https://') && !target.username && !target.password && !target.port
    return direct ? target.origin : undefined
  } catch {
    return undefined
  }
}

/** Карточка должна вести на тот же HTTPS-сайт, что и поиск выбранного магазина. */
export function safeShopUrl(url: string, search?: string) {
  const origin = shopOrigin(url)
  return !!origin && (search === undefined || origin === shopOrigin(search))
}
