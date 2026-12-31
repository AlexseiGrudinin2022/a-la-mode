import { APP_EVENTS, INTERVAL_MS } from './constants'
import { createContext, useContext, useEffect, useState } from 'react'
import { WifiOff } from 'lucide-react'
import { api, type Weather } from './api'
import { useCatalog } from './common'

type Status = 'ok' | 'internet' | 'server' | 'weather'
export const Network = createContext<{
  connection: Status
  remembered?: Weather
  setRemembered: (value: Weather) => void
}>({ connection: 'ok', setRemembered: () => {} })
export function useConnection() {
  const [connection, set] = useState<Status>(navigator.onLine ? 'ok' : 'internet')
  useEffect(() => {
    let active = true
    let sequence = 0
    function offline() {
      sequence++
      set('internet')
    }
    function lost() {
      sequence++
      set(navigator.onLine ? 'server' : 'internet')
    }
    async function probe() {
      if (!navigator.onLine) {
        offline()
        return
      }
      if (document.hidden) return
      const id = ++sequence
      try {
        const data = await api<{ connected: boolean }>('connection')
        if (active && id === sequence) set(data.connected ? 'ok' : 'weather')
      } catch {
        if (active && id === sequence) lost()
      }
    }
    window.addEventListener(APP_EVENTS.offline, lost)
    window.addEventListener('offline', offline)
    window.addEventListener('online', probe)
    document.addEventListener('visibilitychange', probe)
    void probe()
    const timer = setInterval(probe, INTERVAL_MS.connection)
    return () => {
      active = false
      clearInterval(timer)
      window.removeEventListener(APP_EVENTS.offline, lost)
      window.removeEventListener('offline', offline)
      window.removeEventListener('online', probe)
      document.removeEventListener('visibilitychange', probe)
    }
  }, [])
  return connection
}
export function ConnectionNotice() {
  const { connection, remembered } = useContext(Network)
  const cfg = useCatalog()
  const normal = remembered ?? cfg.normal
  if (connection === 'ok') return null
  return (
    <div role="status" className="connectionNotice">
      <WifiOff size={17} />
      <span>
        {connection === 'server'
          ? 'Нет соединения с сервером. Изменения временно недоступны.'
          : connection === 'weather'
            ? 'Нет соединения с источниками погоды.'
            : 'Нет соединения с интернетом.'}{' '}
        {normal && <>{normal.city} · в среднем {normal.average} °C</>}
      </span>
    </div>
  )
}
