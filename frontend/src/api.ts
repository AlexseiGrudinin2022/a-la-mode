import type { EventIcon } from './eventIcons'
import { API_BASE, APP_EVENTS } from './constants'
export type Option = { id: string; label: string; group: string }
export type Category = { id: string; name: string; icon: string; kinds: string[] }
export type Config = {
  categories: Category[]
  normal: Weather | null
  inherited: boolean
  folderVersion: string
  revision: number
  city: string
  temperature: number | null
  kinds: Option[]
  colors: Option[]
  styles: Option[]
  occasions: { id: string; label: string; icon: EventIcon; weather: boolean }[]
  hasPersonal: boolean
  season: Season
}
export type Presentation = 'PHOTO' | 'AUTO' | 'ZIP' | 'PULLOVER' | 'CREW' | 'TEE'
export type Edit = {
  presentation?: Presentation
  name: string
  kind: string
  color: string
  style: string
  favorite: boolean
  draft?: string
  categoryId?: string | null
}
export type Item = Edit & { id: number; demo: boolean; photoId: string }
export type Projection = { x: number; y: number; width: number; height: number }
export type Preview = { projection?: Projection; draft: string; image: string; kind: string; color: string }
export type Product = { id: string; name: string; search: string; reason: string; details: string; style: string | null; air: string | null }
export type Matches = {
  marketplace: string
  stores: string[]
  pause?: { verificationRequired: boolean; retryAt: number } | null
  search: string
  query: string
  neural: boolean
  checkedAt: string | null
  choices: { name: string; url: string; price: number; rating: number | null }[]
}
export type Season = 'WINTER' | 'SPRING' | 'SUMMER' | 'AUTUMN'
export type Weather = {
  refreshInSeconds: number
  source: string
  average: number
  date: string
  city: string
  time: string
  temperature: number
  season: Season
}
export type Look = {
  season: Season | null
  temperature: number | null
  id: number | null
  occasion: string
  tip: string
  items: Item[]
  suggestions: Product[]
  missing: string[]
}
export type Purchase = { id: number; product: Product; bought: boolean }
export type Wardrobe = { demo: boolean; items: Item[]; looks: Look[]; purchases: Purchase[] }

export const photo = (item: Item, view = item.presentation) =>
  API_BASE + 'photos/' + item.photoId + (view && view !== 'PHOTO' ? '?view=' + view : '')
export const label = (options: Option[], id: string) => options.find((o) => o.id === id)?.label ?? ''
export const message = (e: unknown) => (e instanceof Error ? e.message : 'Повторите попытку.')

export type Account = { id: number; login: string; primary: boolean; role: 'ADMIN' | 'VISITOR' }
let csrf = ''
export async function session() {
  const result = await api<{ account: Account | null; csrf: string; registration: boolean }>('auth/session')
  csrf = result.csrf
  return result
}

export async function api<T>(url: string, method = 'GET', data?: unknown): Promise<T> {
  const form = data instanceof FormData
  const response = await fetch(API_BASE + url, {
    method,
    headers: {
      ...(!form && data ? { 'Content-Type': 'application/json' } : {}),
      ...(method !== 'GET' ? { 'X-CSRF-TOKEN': csrf } : {}),
    },
    body: form ? data : JSON.stringify(data),
  }).catch(() => {
    window.dispatchEvent(new Event(APP_EVENTS.offline))
    throw new Error('Нет соединения с сервером. Проверьте сеть.')
  })
  if (!response.ok) {
    if (response.status === 401 && !url.startsWith('auth/')) {
      window.dispatchEvent(new Event(APP_EVENTS.sessionExpired))
      throw new Error('Войдите в аккаунт заново.')
    }
    if (response.status === 429) throw new Error('Слишком много попыток. Попробуйте через минуту.')
    if (response.status === 403) {
      window.dispatchEvent(new Event(APP_EVENTS.sessionExpired))
      throw new Error('Доступ ограничен. Обновите страницу.')
    }
    const problem = await response.json().catch(() => ({}))
    throw new Error(problem.detail ?? 'Сервер недоступен. Попробуйте ещё раз.')
  }
  return response.status === 204 ? (undefined as T) : response.json()
}

/** Сервер возвращает актуальную покупку. Новые товары отображаются первыми. */
export function updatePurchase(rows: Purchase[], purchase: Purchase) {
  const index = rows.findIndex((row) => row.product.id === purchase.product.id)
  if (index < 0) return [purchase, ...rows]
  const next = rows.slice()
  next[index] = purchase
  return next
}

// PUT создаёт покупку, если её ещё нет. DELETE должен дождаться предыдущей отметки.
export function createPurchaseWriter() {
  let pending = Promise.resolve()
  function enqueue<T>(request: () => Promise<T>) {
    const result = pending.then(request)
    // Ошибку получает вызывающий код. Следующее действие остаётся доступным.
    pending = result.then(() => undefined, () => undefined)
    return result
  }
  return {
    save: (product: Product['id'], demo: boolean, bought: boolean, style?: string | null, air?: string | null) =>
      enqueue(() => api<Purchase>('purchases', 'PUT', { product, demo, bought, style, air })),
    remove: (id: number) => enqueue(() => api<void>('purchases/' + id, 'DELETE')),
  }
}

async function items(demo: boolean) {
  const result: Item[] = []
  for (let page = 0; ; page++) {
    const batch = await api<{ items: Item[]; total: number }>('items?demo=' + demo + '&page=' + page)
    result.push(...batch.items)
    if (result.length >= batch.total || !batch.items.length) return result
  }
}
export async function load(demo: boolean): Promise<Wardrobe> {
  const [all, looks, purchases] = await Promise.all([
    items(demo),
    api<Look[]>('looks?demo=' + demo),
    api<Purchase[]>('purchases?demo=' + demo),
  ])
  return { demo, items: all, looks, purchases }
}
