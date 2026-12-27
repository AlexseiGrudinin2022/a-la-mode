import { LIMITS } from './constants'
import { useEffect, useState } from 'react'
import {
  CloudSun,
  CalendarDays,
  UsersRound,
  Settings2,
  ShoppingBag,
  Shapes,
  ChevronRight,
  RotateCcw,
  Check,
  Eye,
  EyeOff,
} from 'lucide-react'
import { version } from '../package.json'
import { api, message, type Account, type Category, type Season } from './api'
import { Users } from './Account'
import { Dialog } from './common'
import Categories from './Categories'
import { seasons } from './Weather'

type WeatherRules = {
  city: string
  season: Season | null
  temperature: number | null
  cold: number
  cool: number
  mild: number
  warm: number
  winter: string
  spring: string
  summer: string
  autumn: string
}
type Offer = { id: string; name: string; url: string; enabled: boolean }
type Settings = {
  revision: number
  categories: Category[]
  weather: WeatherRules
  events: { id: string; name: string; enabled: boolean }[]
  offers: Offer[]
  limit: number
  registration: boolean
}
type Data = { settings: Settings; defaults: Settings; yandexConfigured: boolean }
type Props = { me: Account; close: () => void; changed: () => Promise<void> }
const parts = {
  users: ['Пользователи', 'Учётные записи и роли', UsersRound],
  categories: ['Категории по умолчанию', 'Начальный набор папок', Shapes],
  weather: ['Погода и сезоны', 'Местоположение и границы температур', CloudSun],
  events: ['События', 'Названия и доступность для подбора', CalendarDays],
  offers: ['Товары Ozon', 'Карточки и число рекомендаций', ShoppingBag],
  system: ['Система', 'Регистрация и версия приложения', Settings2],
} as const
const air = { COLD: 'Холодно', COOL: 'Прохладно', MILD: 'Умеренно', WARM: 'Тепло', HOT: 'Жарко' }
function WeatherForm({
  w,
  change,
  configured,
}: {
  w: WeatherRules
  change: (rule: WeatherRules) => void
  configured: boolean
}) {
  const [fixed, setFixed] = useState(w.temperature != null || !!w.season)
  const limits = ['cold', 'cool', 'mild', 'warm'] as const
  return (
    <>
      <p className="adminHint">
        Яндекс Погода · {configured ? 'ключ API задан' : 'открытая страница, Jsoup'}. При недоступности
        прогноза используем среднюю температуру для местности на текущую дату.
      </p>
      <div className="viewSwitch adminSwitch">
        <button
          type="button"
          aria-pressed={!fixed}
          onClick={() => {
            setFixed(false)
            change({ ...w, temperature: null, season: null })
          }}
        >
          По геопозиции
        </button>
        <button
          type="button"
          aria-pressed={fixed}
          onClick={() => {
            setFixed(true)
            change({ ...w, city: '', temperature: w.temperature ?? 15 })
          }}
        >
          Вручную
        </button>
      </div>
      {!fixed ? (
        <label>
          Город без доступа к геопозиции
          <input
            value={w.city}
            maxLength={LIMITS.city}
            placeholder="При отказе — средняя для Москвы"
            onChange={(e) => change({ ...w, city: e.target.value })}
          />
        </label>
      ) : (
        <div className="columns">
          <label>
            Сезон
            <select
              value={w.season ?? ''}
              onChange={(e) => change({ ...w, season: (e.target.value || null) as Season | null })}
            >
              <option value="">По календарю</option>
              {Object.entries(seasons).map(([v, s]) => (
                <option key={v} value={v}>
                  {s.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Температура, °C
            <input
              type="number"
              min={LIMITS.temperatureMin}
              max={LIMITS.temperatureMax}
              required
              value={w.temperature ?? ''}
              onChange={(e) =>
                change({ ...w, temperature: e.target.value === '' ? null : Number(e.target.value) })
              }
            />
          </label>
        </div>
      )}
      <div>
        <h3>Верхние границы, °C</h3>
        <div className="temperatureRules">
          {limits.map((key, i) => (
            <label key={key}>
              {['Холодно', 'Прохладно', 'Умеренно', 'Тепло'][i]}
              <input
                type="number"
                min={LIMITS.temperatureMin}
                max={LIMITS.temperatureMax - 1}
                required
                value={w[key] ?? ''}
                onChange={(e) =>
                  change({ ...w, [key]: e.target.value === '' ? null : Number(e.target.value) })
                }
              />
            </label>
          ))}
        </div>
        <p>Жарко — выше {w.warm} °C. Каждая граница должна быть больше предыдущей.</p>
      </div>
      <div>
        <h3>Если указали только сезон</h3>
        <div className="columns">
          {(['winter', 'spring', 'summer', 'autumn'] as const).map((key, i) => (
            <label key={key}>
              {Object.values(seasons)[i].name}
              <select value={w[key]} onChange={(e) => change({ ...w, [key]: e.target.value })}>
                {Object.entries(air).map(([id, name]) => (
                  <option key={id} value={id}>
                    {name}
                  </option>
                ))}
              </select>
            </label>
          ))}
        </div>
      </div>
      <small>Города — GeoNames. Климатические нормы — WorldClim 2.1, 1970–2000.</small>
    </>
  )
}

export default function Administration({ me, close, changed }: Props) {
  const [data, set] = useState<Data>()
  const [section, show] = useState<keyof typeof parts>()
  const [draft, edit] = useState<Settings>()
  const [offer, choose] = useState(0)
  const [busy, wait] = useState(false)
  const [error, fail] = useState('')
  const [notice, tell] = useState('')
  const [epoch, reset] = useState(0)
  useEffect(() => {
    api<Data>('admin/settings')
      .then((d) => {
        set(d)
        edit(d.settings)
      })
      .catch((e) => fail(message(e)))
  }, [])
  function open(part?: keyof typeof parts) {
    show(part)
    fail('')
    tell('')
    edit(data?.settings)
    choose(0)
  }
  async function save(next: unknown) {
    wait(true)
    try {
      const updated = await api<Data>('admin/settings', 'PUT', next)
      set(updated)
      edit(updated.settings)
      await changed()
    } finally {
      wait(false)
    }
  }
  const back = () => open()
  if (section === 'users') return <Users me={me} close={close} back={back} />
  if (!data || !draft || !section)
    return (
      <Dialog wide title="Администрирование" close={close}>
        {error ? (
          <p role="alert">{error}</p>
        ) : data ? (
          <>
            <p>Общие настройки приложения для всех аккаунтов</p>
            <div className="adminGrid">
              {(Object.keys(parts) as (keyof typeof parts)[]).map((key) => {
                const [title, subtitle, Icon] = parts[key]
                return (
                  <button aria-label={title} key={key} onClick={() => open(key)}>
                    <span className="adminGlyph">
                      <Icon />
                    </span>
                    <span>
                      <strong>{title}</strong>
                      <small>{subtitle}</small>
                    </span>
                    <ChevronRight size={16} />
                  </button>
                )
              })}
            </div>
            {notice && (
              <p role="status" className="adminHint">
                <Check size={16} /> {notice}
              </p>
            )}
          </>
        ) : (
          <p>Загружаем настройки…</p>
        )}
      </Dialog>
    )
  if (section === 'categories')
    return (
      <Categories
        close={close}
        changed={changed}
        template={{
          list: draft.categories,
          defaults: data.defaults.categories,
          back,
          save: (categories) => save({ ...draft, categories }),
        }}
      />
    )
  const selected = draft.offers[offer]
  function updateOffer(p: Partial<Offer>) {
    if (draft) edit({ ...draft, offers: draft.offers.map((o, i) => (i === offer ? { ...o, ...p } : o)) })
  }
  function restore() {
    const defaults = data!.defaults
    const values =
      section === 'system'
        ? { registration: defaults.registration }
        : section === 'offers'
          ? { offers: defaults.offers, limit: defaults.limit }
          : section === 'weather'
            ? { weather: defaults.weather }
            : { events: defaults.events }
    edit({ ...draft!, ...values })
    reset((n) => n + 1)
    fail('')
  }
  return (
    <Dialog
      wide
      title={parts[section][0]}
      close={() => {
        if (!busy) close()
      }}
      back={busy ? undefined : back}
    >
      <form
        className="stack adminForm"
        onSubmit={async (e) => {
          e.preventDefault()
          fail('')
          try {
            await save(draft)
            show(undefined)
            tell('Настройки сохранены')
          } catch (err) {
            fail(message(err))
          }
        }}
      >
        {section === 'weather' && (
          <WeatherForm
            key={epoch}
            w={draft.weather}
            configured={data.yandexConfigured}
            change={(weather) => edit({ ...draft, weather })}
          />
        )}
        {section === 'events' && (
          <>
            <p>Значок глаза определяет, можно ли выбрать событие. Сохранённые образы останутся доступны.</p>
            {draft.events.map((event, i) => {
              const update = (patch: Partial<typeof event>) =>
                edit({
                  ...draft,
                  events: draft.events.map((row, n) => (n === i ? { ...row, ...patch } : row)),
                })
              return (
                <div key={event.id} className="row eventRule">
                  <label className="grow">
                    <input
                      aria-label={data.defaults.events.find((o) => o.id === event.id)?.name}
                      required
                      maxLength={LIMITS.label}
                      value={event.name}
                      onChange={(e) => update({ name: e.target.value })}
                    />
                  </label>
                  <button
                    type="button"
                    className="icon"
                    aria-label={(event.enabled ? 'Скрыть ' : 'Показать ') + event.name}
                    aria-pressed={event.enabled}
                    onClick={() => update({ enabled: !event.enabled })}
                  >
                    {event.enabled ? <Eye /> : <EyeOff />}
                  </button>
                </div>
              )
            })}
          </>
        )}
        {section === 'offers' && (
          <>
            <label>
              Рекомендаций на образ
              <input
                type="number"
                required
                min={0}
                max={LIMITS.recommendations}
                value={draft.limit ?? ''}
                onChange={(e) => edit({ ...draft, limit: Number(e.target.value) })}
              />
            </label>
            <label>
              Позиция в каталоге
              <select value={offer} onChange={(e) => choose(Number(e.target.value))}>
                {draft.offers.map((o, i) => (
                  <option key={o.id} value={i}>
                    {data.defaults.offers.find((p) => p.id === o.id)?.name}
                    {!o.enabled ? ' · скрыт' : ''}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Название товара
              <input
                required
                maxLength={LIMITS.offer}
                value={selected.name}
                onChange={(e) => updateOffer({ name: e.target.value })}
              />
            </label>
            <label>
              Ссылка на Ozon
              <input
                required
                type="url"
                maxLength={LIMITS.productUrl}
                value={selected.url}
                onChange={(e) => updateOffer({ url: e.target.value })}
              />
            </label>
            <label className="checkLine">
              <input
                type="checkbox"
                checked={selected.enabled}
                onChange={(e) => updateOffer({ enabled: e.target.checked })}
              />
              Рекомендовать этот товар
            </label>
            <p>Изменения карточки будут видны и в ранее сохранённых списках покупок.</p>
          </>
        )}
        {section === 'system' && (
          <>
            <h3>À la Mode · v{version}</h3>
            <label className="checkLine">
              <input
                type="checkbox"
                checked={draft.registration}
                onChange={(e) => edit({ ...draft, registration: e.target.checked })}
              />
              Разрешить самостоятельную регистрацию
            </label>
            <p>При закрытой регистрации администратор по-прежнему может создавать пользователей вручную.</p>
          </>
        )}
        {error && <p role="alert">{error}</p>}
        <div className="row space adminBottom">
          <button type="button" className="row link" onClick={restore}>
            <RotateCcw size={16} />
            По умолчанию
          </button>
          <button className="btn dark" disabled={busy}>
            Сохранить
          </button>
        </div>
      </form>
    </Dialog>
  )
}
