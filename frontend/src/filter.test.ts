import { expect, it } from 'vitest'
import { indexCatalog, visible, initial } from './filter'
import type { Item } from './api'
const cfg = indexCatalog({
  kinds: [{ id: 'SHIRT', label: 'Рубашка', group: 'UPPER' }],
  colors: [{ id: 'BLACK', label: 'Чёрный', group: '#000' }],
})
const items = ['Б', 'А'].map((name, i) => ({
  kind: 'SHIRT',
  color: 'BLACK',
  favorite: i === 1,
  name,
})) as Item[]
it('combines folder, color, search and favorites', () => {
  expect(visible(items, cfg, 'UPPER', ' черн ', true, { ...initial, color: 'BLACK' })).toEqual([items[1]])
  expect(visible(items, cfg, 'LOWER', '', false, initial)).toEqual([])
})
it('keeps a named garment searchable while a catalog entry is unavailable', () => {
  const unknown = { ...items[0], name: 'Шёлк', kind: 'UNKNOWN', color: 'UNKNOWN' }
  expect(visible([unknown], cfg, '', 'шелк', false, initial)).toEqual([unknown])
  expect(visible([unknown], cfg, 'UPPER', '', false, initial)).toEqual([])
})

it('sorts a copy', () => {
  expect(visible(items, cfg, '', '', false, { ...initial, sorting: 'name' })[0].name).toBe('А')
  expect(items[0].name).toBe('Б')
})
it('uses the manual folder first and returns to automatic placement after reset', () => {
  const moved = { ...items[0], categoryId: 'custom' }
  expect(visible([moved], cfg, 'UPPER', '', false, initial)).toEqual([])
  expect(visible([moved], cfg, 'custom', '', false, initial)).toEqual([moved])
  expect(visible([{ ...moved, categoryId: null }], cfg, 'UPPER', '', false, initial)).toHaveLength(1)
})
