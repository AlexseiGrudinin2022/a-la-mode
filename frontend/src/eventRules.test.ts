import { describe, expect, it } from 'vitest'
import { eventError, mode, newEvent, setGroup, toggle } from './eventRules'

const rule = { ...newEvent(['UPPER', 'ACCESSORY']), name: 'Вернисаж' }

describe('Конструктор событий', () => {
  it('не открывает доступ всем при пустом выборе', () => {
    expect(eventError(rule, [], true)).toContain('пользователей')
    expect(eventError(rule, [], false)).toBe('')
  })
  it('не дублирует названия при копировании', () => {
    expect(eventError({ ...rule, name: ' вернисаж ' }, [{ ...rule, id: 'a' }], false)).toContain('уже есть')
  })
  it('меняет режим группы и сбрасывает исключённые аксессуары', () => {
    const next = setGroup({ ...rule, accessories: ['SCARF'] }, 'ACCESSORY', 'off')
    expect(mode(next, 'ACCESSORY')).toBe('off')
    expect(next.accessories).toEqual([])
    const required = setGroup(next, 'UPPER', 'required')
    expect(required.optional).toEqual([])
    expect(eventError(setGroup(required, 'DRESS', 'required'), [], false)).toContain('Платье')
    expect(eventError(setGroup(required, 'UPPER', 'off'), [], false)).toContain('группу')
  })
  it('учитывает порядок выбора рекомендаций', () => {
    expect(toggle(toggle(['belt', 'bag'], 'belt'), 'belt')).toEqual(['bag', 'belt'])
  })
})
