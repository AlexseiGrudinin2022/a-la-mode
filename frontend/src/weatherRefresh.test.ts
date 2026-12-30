import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { followWeather, forCity } from './weatherRefresh'

describe('Обновление погоды', () => {
  it('использует норму выбранного города и не подменяет геопозицию последним городом', () => {
    const last = { city: 'Санкт-Петербург, Россия', average: -5 }
    const normal = { city: 'Москва, Россия', average: -7 }
    expect(forCity(' москва ', last, normal)).toBe(normal)
    expect(forCity('Омск', last, normal)).toBeUndefined()
    expect(forCity('', last, normal)).toBeUndefined()
    expect(forCity('Санкт-Петербург', last, null)).toBe(last)
  })

  beforeEach(() => {
    vi.useFakeTimers()
    vi.stubGlobal('document', Object.assign(new EventTarget(), { hidden: false }))
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  function visibility(hidden: boolean) {
    Object.assign(document, { hidden })
    document.dispatchEvent(new Event('visibilitychange'))
  }

  it('обновляет данные в начале каждого местного часа, затем останавливается', async () => {
    const load = vi.fn().mockResolvedValueOnce(15).mockResolvedValue(3600)
    const stop = followWeather(load)
    await vi.advanceTimersByTimeAsync(14_999)
    expect(load).toHaveBeenCalledTimes(1)
    await vi.advanceTimersByTimeAsync(1)
    expect(load).toHaveBeenCalledTimes(2)
    await vi.advanceTimersByTimeAsync(3_600_000)
    expect(load).toHaveBeenCalledTimes(3)
    stop()
    await vi.advanceTimersByTimeAsync(3_600_000)
    expect(load).toHaveBeenCalledTimes(3)
  })

  it('пропускает запрос в фоне и один раз обновляет при возврате', async () => {
    const load = vi.fn().mockResolvedValue(30)
    const stop = followWeather(load)
    visibility(true)
    await vi.advanceTimersByTimeAsync(60_000)
    expect(load).toHaveBeenCalledTimes(1)
    visibility(false)
    visibility(false)
    expect(load).toHaveBeenCalledTimes(2)
    stop()
  })

  it('не применяет запоздалый ответ после перехода к ручному выбору', async () => {
    const apply = vi.fn()
    const stop = followWeather(async (active) => {
      await Promise.resolve()
      if (active()) apply()
      return 10
    })
    stop()
    await vi.advanceTimersByTimeAsync(20_000)
    expect(apply).not.toHaveBeenCalled()
  })
})
