import type { EventIcon } from './eventIcons'

export type EventRule = {
  id: string | null
  name: string
  icon: EventIcon
  enabled: boolean
  styles: string[]
  colors: string[]
  required: string[]
  optional: string[]
  accessories: string[]
  weather: boolean
  layer: boolean
  tip: string
  automatic: boolean
  products: string[]
  users: number[]
}
export type Offer = { id: string; name: string; keywords: string; budget: number | null; minRating: number | null; enabled: boolean }

export function newEvent(groups: string[]): EventRule {
  return {
    id: null,
    name: '',
    icon: 'STAR',
    enabled: true,
    styles: [],
    colors: [],
    required: [],
    optional: groups,
    accessories: [],
    weather: true,
    layer: false,
    tip: '',
    automatic: true,
    products: [],
    users: [],
  }
}

export function toggle<T>(values: T[], value: T): T[] {
  return values.includes(value) ? values.filter((v) => v !== value) : [...values, value]
}

export function mode(rule: EventRule, group: string) {
  return rule.required.includes(group) ? 'required' : rule.optional.includes(group) ? 'optional' : 'off'
}

export function setGroup(rule: EventRule, group: string, value: string): EventRule {
  const update = (key: 'required' | 'optional') => [
    ...rule[key].filter((id) => id !== group),
    ...(key === value ? [group] : []),
  ]
  return {
    ...rule,
    required: update('required'),
    optional: update('optional'),
    accessories: group === 'ACCESSORY' && value === 'off' ? [] : rule.accessories,
    layer: group === 'OUTER' && value !== 'optional' ? false : rule.layer,
  }
}

export function eventError(rule: EventRule, events: EventRule[], restricted: boolean) {
  const name = rule.name.trim().toLowerCase()
  if (!name) return 'Укажите название на вкладке «Основное».'
  if (events.some((e) => e.id !== rule.id && e.name.toLowerCase() === name))
    return 'Событие с таким названием уже есть.'
  if (!rule.required.length && !rule.optional.length)
    return 'Выберите хотя бы одну группу на вкладке «Состав».'
  if (rule.required.includes('DRESS') && rule.required.some((g) => ['UPPER', 'LOWER'].includes(g)))
    return 'Платье заменяет верх и низ. Измените обязательные группы на вкладке «Состав».'
  if (restricted && !rule.users.length) return 'Отметьте пользователей на вкладке «Доступ».'
  return ''
}
