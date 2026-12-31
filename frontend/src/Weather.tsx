import { LIMITS, WEATHER_LINKS } from './constants'
import { useState, useEffect, useContext } from 'react'
import { Snowflake, Sun, Leaf, Flower2, MapPin, CloudSun, RefreshCw, LocateFixed } from 'lucide-react'
import { api, message, type Weather, type Look, type Season } from './api'
import { Network } from './Network'
import { useCatalog } from './common'
import { followWeather, forCity, locate } from './weatherRefresh'

export const seasons = {
  WINTER: { name: 'Зима', Icon: Snowflake },
  SPRING: { name: 'Весна', Icon: Flower2 },
  SUMMER: { name: 'Лето', Icon: Sun },
  AUTUMN: { name: 'Осень', Icon: Leaf },
}

export function Conditions({ look }: { look: Look }) {
  if (!look.season) return null
  const { name, Icon } = seasons[look.season]
  return (
    <span className="conditions">
      <Icon aria-hidden size={16} />
      {name}
      {look.temperature != null && ' · ' + (look.temperature > 0 ? '+' : '') + look.temperature + ' °C'}
    </span>
  )
}

export type ForecastProps = { city: string; rememberCity: (city: string) => void }

export function useWeather({ city, rememberCity, skip }: ForecastProps & { skip: boolean }) {
  const cfg = useCatalog()
  const { connection, remembered, setRemembered } = useContext(Network)
  const [season, setSeason] = useState(cfg.season)
  const [temperature, setTemperature] = useState(cfg.temperature?.toString() ?? '')
  const [query, setQuery] = useState(city || cfg.city)
  const [weather, setWeather] = useState<Weather>()
  const [error, setError] = useState('')
  const [invalid, setInvalid] = useState(false)
  const [loading, setLoading] = useState(!skip && cfg.temperature == null)
  const [expanded, toggle] = useState(false)
  // null означает ручные условия. Пустая строка запрашивает координаты устройства.
  const [target, setTarget] = useState<{ city: string } | null>(
    city || cfg.temperature == null ? { city } : null,
  )
  const [fixed, setFixed] = useState(!target)
  function manual() {
    setTarget(null)
    setFixed(false)
    setLoading(false)
    setWeather(undefined)
    setError('')
    setInvalid(false)
  }
  function lookup(name: string) {
    setLoading(true)
    setFixed(false)
    toggle(false)
    setTarget({ city: name })
  }

  useEffect(() => {
    if (skip || !target) return
    let previous = remembered
    return followWeather(async (active) => {
      setLoading(true)
      setError('')
      let requestedCity = target.city || cfg.city
      try {
        const coords = target.city ? undefined : await locate()
        if (!active()) return
        if (coords) requestedCity = ''
        const place = coords ?? { city: requestedCity }
        if (!target.city && !coords) {
          setError('Место не определено. Чтобы сменить город, нажмите «По городу».')
        }
        const data = await api<Weather>('weather', 'POST', {
          ...place,
          offset: -new Date().getTimezoneOffset(),
          offline: connection === 'internet' || !navigator.onLine,
        })
        if (!active()) return
        setTemperature(String(data.temperature))
        setSeason(data.season)
        setInvalid(false)
        setWeather(data)
        previous = data
        setRemembered(data)
        rememberCity(target.city)
        return data.refreshInSeconds
      } catch (e) {
        if (!active()) return
        setInvalid(false)
        const fallback = forCity(requestedCity, previous, cfg.normal)
        if (!fallback) {
          setWeather(undefined)
          setTemperature('')
          setSeason(cfg.season)
          setError(message(e) + ' Выберите сезон или введите температуру вручную.')
          return
        }
        setTemperature(String(fallback.average))
        setSeason(fallback.season)
        setWeather({ ...fallback, source: 'NORMAL', temperature: fallback.average, time: '' })
        setError(message(e))
        return fallback.refreshInSeconds
      } finally {
        if (active()) setLoading(false)
      }
    })
  }, [target, connection, skip, cfg.city])
  const fields = (
    <section className="weather" aria-label="Погода">
      <div className="row space">
        <strong className="row">
          <CloudSun size={20} />
          Погода
        </strong>
        <div className="row">
          <button
            type="button"
            aria-label="По геопозиции"
            title="По геопозиции"
            className="cityToggle"
            onClick={() => lookup('')}
          >
            <LocateFixed size={17} />
          </button>
          <button
            type="button"
            className="cityToggle"
            aria-expanded={expanded}
            onClick={() => toggle(!expanded)}
          >
            <MapPin size={16} />
            {expanded ? 'Скрыть' : 'По городу'}
          </button>
        </div>
      </div>
      {expanded && (
        <form
          className="row"
          onSubmit={(e) => {
            e.preventDefault()
            lookup(query.trim())
          }}
        >
          <label className="grow">
            <input
              aria-label="Город"
              placeholder="Например, Казань"
              autoComplete="address-level2"
              value={query}
              maxLength={LIMITS.city}
              required
              onChange={(e) => setQuery(e.currentTarget.value)}
            />
          </label>
          <button className="btn" disabled={query.trim().length < 2}>
            Узнать
          </button>
        </form>
      )}
      {error && <small role={expanded ? 'alert' : 'status'}>{error}</small>}
      <div className="columns">
        <label>
          Сезон
          <select
            value={season}
            onChange={(e) => {
              manual()
              setSeason(e.currentTarget.value as Season)
              setTemperature('')
            }}
          >
            {Object.entries(seasons).map(([id, opt]) => (
              <option key={id} value={id}>
                {opt.name}
              </option>
            ))}
          </select>
        </label>
        <label>
          На улице, °C
          <input
            type="number"
            step={1}
            min={LIMITS.temperatureMin}
            max={LIMITS.temperatureMax}
            placeholder="По сезону"
            value={temperature}
            aria-invalid={invalid}
            onChange={(e) => {
              manual()
              setInvalid(!e.currentTarget.validity.valid)
              setTemperature(e.currentTarget.value)
            }}
          />
        </label>
      </div>
      {invalid && (
        <small role="alert">
          Введите целое число от {LIMITS.temperatureMin} до +{LIMITS.temperatureMax} °C.
        </small>
      )}
      {!target && (
        <div className="weatherManual">
          <small>
            {fixed
              ? 'Условия заданы администратором'
              : temperature === ''
                ? 'Подбор по сезону'
                : 'Температура задана вручную'}
          </small>
          <button type="button" className="cityToggle" onClick={() => lookup(city)}>
            <RefreshCw size={15} /> Погода сейчас
          </button>
        </div>
      )}
      {loading ? (
        <small role="status">Узнаём погоду…</small>
      ) : (
        weather && (
          <small className="weatherInfo">
            <span>
              {weather.city} ·{' '}
              {weather.source === 'NORMAL'
                ? 'средняя на ' + weather.date.split('-').reverse().join('.')
                : weather.time}
              <button type="button" aria-label="Обновить погоду" onClick={() => lookup(target?.city ?? city)}>
                <RefreshCw size={14} />
              </button>
            </span>
            {weather.source === 'NORMAL' ? (
              <a href={WEATHER_LINKS.normals} target="_blank" rel="noopener noreferrer">
                Оценка по WorldClim
              </a>
            ) : weather.source === 'OPEN_METEO' ? (
              <a href={WEATHER_LINKS.openMeteo} target="_blank" rel="noopener noreferrer">
                Погода от Open-Meteo
              </a>
            ) : (
              <a href={WEATHER_LINKS.yandex} target="_blank" rel="noopener noreferrer">
                {weather.source === 'YANDEX_API' ? 'Яндекс Погода · API' : 'Яндекс Погода'}
              </a>
            )}
          </small>
        )
      )}
    </section>
  )
  return {
    fields,
    disabled: invalid || loading,
    conditions: { season, temperature: temperature === '' ? null : Number(temperature) },
  }
}
