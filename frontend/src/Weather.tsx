import { LIMITS, INTERVAL_MS, WEATHER_LINKS } from './constants'
import { useState, useEffect, useRef, useContext } from 'react'
import { Snowflake, Sun, Leaf, Flower2, MapPin, CloudSun, RefreshCw, LocateFixed } from 'lucide-react'
import { api, message, type Weather, type Look, type Season } from './api'
import { Network } from './Network'
import { useCatalog } from './common'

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
  const sequence = useRef(0)
  const mode = useRef<'auto' | 'manual' | 'city' | 'location'>(city ? 'city' : 'auto')
  const point = useRef<{ latitude: number; longitude: number } | undefined>(undefined)
  function apply(data: Weather) {
    setTemperature(String(data.temperature))
    setSeason(data.season)
    setInvalid(false)
    setWeather(data)
    setRemembered(data)
  }
  function average(data = remembered ?? cfg.normal) {
    apply({ ...data, source: 'NORMAL', temperature: data.average, time: '' })
  }
  async function lookup(text: string, explicit = false) {
    const id = ++sequence.current
    setLoading(true)
    setError('')
    let name = text
    try {
      if (!text) {
        if (!point.current && navigator.geolocation && window.isSecureContext) {
          try {
            const coords = await new Promise<GeolocationCoordinates>((resolve, reject) =>
              navigator.geolocation.getCurrentPosition((p) => resolve(p.coords), reject, {
                timeout: INTERVAL_MS.geolocation,
                maximumAge: INTERVAL_MS.positionAge,
                enableHighAccuracy: false,
              }),
            )
            if (id !== sequence.current) return
            point.current = {
              latitude: Number(coords.latitude.toFixed(2)),
              longitude: Number(coords.longitude.toFixed(2)),
            }
          } catch {
            if (id !== sequence.current) return
          }
        }
        if (!point.current) {
          if (explicit) setError('Геопозиция недоступна. Разрешите доступ на HTTPS или выберите город.')
          if (!cfg.city) {
            average(cfg.normal)
            if (!explicit) setError('Геопозиция недоступна. Укажите город для местной погоды.')
            toggle(explicit)
            return
          }
          name = cfg.city
        }
      }
      if (connection === 'server') {
        average()
        return
      }
      const data = await api<Weather>('weather', 'POST', {
        ...(name ? { city: name } : point.current),
        offset: -new Date().getTimezoneOffset(),
        offline: connection !== 'ok' || !navigator.onLine,
      })
      if (id !== sequence.current) return
      apply(data)
      if (explicit && (text || point.current)) {
        mode.current = text ? 'city' : 'location'
        rememberCity(text)
      }
      toggle(false)
    } catch (e) {
      if (id !== sequence.current) return
      average()
      setError(message(e))
      toggle(true)
    } finally {
      if (id === sequence.current) setLoading(false)
    }
  }
  useEffect(() => {
    if (skip || mode.current === 'manual') return
    if (mode.current === 'auto' && cfg.temperature != null && connection === 'ok') {
      setSeason(cfg.season)
      setTemperature(String(cfg.temperature))
      setWeather(undefined)
      setLoading(false)
    } else {
      void lookup(mode.current === 'city' ? city : '')
    }
    return () => {
      sequence.current++
    }
  }, [connection, skip])
  function manual() {
    mode.current = 'manual'
    sequence.current++
    setLoading(false)
    setWeather(undefined)
    setError('')
    rememberCity('')
  }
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
            onClick={() => {
              point.current = undefined
              void lookup('', true)
            }}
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
            void lookup(query.trim(), true)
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
              <button
                type="button"
                aria-label="Обновить погоду"
                onClick={() => void lookup(mode.current === 'city' ? city : '')}
              >
                <RefreshCw size={14} />
              </button>
            </span>
            {weather.source === 'NORMAL' ? (
              <a href={WEATHER_LINKS.normals} target="_blank" rel="noopener noreferrer">
                Оценка по WorldClim
              </a>
            ) : (
              <a href={WEATHER_LINKS.yandex} target="_blank" rel="noopener noreferrer">
                Яндекс Погода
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
