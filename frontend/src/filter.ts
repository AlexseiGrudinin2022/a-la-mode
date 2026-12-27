import type { Config, Item } from './api'
export type Filter = { kind: string; color: string; style: string; sorting: string }
export const initial: Filter = { kind: '', color: '', style: '', sorting: 'new' }
export function indexCatalog({ kinds, colors }: Pick<Config, 'kinds' | 'colors'>) {
  return {
    kinds: new Map(kinds.map((option) => [option.id, option])),
    colors: new Map(colors.map((option) => [option.id, option])),
  }
}

const normalized = (s: string) => s.toLowerCase().trim().replaceAll('ё', 'е')
export function visible(
  items: Item[],
  catalog: ReturnType<typeof indexCatalog>,
  group: string,
  query: string,
  fav: boolean,
  f: Filter,
) {
  const term = normalized(query)
  const filtered = items.filter((i) => {
    const kind = catalog.kinds.get(i.kind)
    return (
      (!group || (i.categoryId ?? kind?.group) === group) &&
      (!fav || i.favorite) &&
      (!f.kind || i.kind === f.kind) &&
      (!f.color || i.color === f.color) &&
      (!f.style || i.style === f.style) &&
      (!term ||
        normalized([i.name, kind?.label, catalog.colors.get(i.color)?.label].join(' ')).includes(term))
    )
  })
  if (f.sorting === 'name') return filtered.sort((a, b) => a.name.localeCompare(b.name, 'ru'))
  if (f.sorting === 'old') return filtered.reverse()
  return filtered
}
