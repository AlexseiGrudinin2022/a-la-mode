import { INTERVAL_MS } from './constants'

// При смене города не подставляем температуру из предыдущего подбора.
export function forCity<T extends { city: string }>(city: string, ...reports: (T | null | undefined)[]) {
  const name = city.trim().toLocaleLowerCase()
  if (!name) return
  return reports.find((r) => r?.city.split(',')[0].trim().toLocaleLowerCase() === name)
}

export async function locate() {
  if (!window.isSecureContext || !navigator.geolocation) return undefined
  try {
    const coords = await new Promise<GeolocationCoordinates>((resolve, reject) =>
      navigator.geolocation.getCurrentPosition((p) => resolve(p.coords), reject, {
        timeout: INTERVAL_MS.geolocation,
        maximumAge: INTERVAL_MS.positionAge,
        enableHighAccuracy: false,
      }),
    )
    return {
      latitude: Number(coords.latitude.toFixed(2)),
      longitude: Number(coords.longitude.toFixed(2)),
    }
  } catch {
    return undefined
  }
}

// Сервер знает часовой пояс города. После сна вкладки проверяем пропущенную границу часа.
export function followWeather(load: (active: () => boolean) => Promise<number | undefined>) {
  let stopped = false
  let next = 0
  let timer: ReturnType<typeof setTimeout> | undefined
  async function check() {
    if (stopped || document.hidden || Date.now() < next) return
    clearTimeout(timer)
    next = Infinity
    const seconds = await load(() => !stopped)
    if (stopped) return
    const delay = seconds && seconds > 0 ? seconds * 1000 : INTERVAL_MS.weather
    next = Date.now() + delay
    timer = setTimeout(() => {
      next = 0
      void check()
    }, delay)
  }
  document.addEventListener('visibilitychange', check)
  void check()
  return () => {
    stopped = true
    clearTimeout(timer)
    document.removeEventListener('visibilitychange', check)
  }
}
