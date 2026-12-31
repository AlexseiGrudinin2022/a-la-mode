import { renderToStaticMarkup } from 'react-dom/server'
import { expect, it } from 'vitest'
import { matchesStore, ProductLink, safeShopUrl, searchTarget } from './ProductLink'

it('renders form text as text and omits an unsafe search link', () => {
  const product = {
    id: 'knit', name: "O'Neil <b>свитер</b>", reason: '<i>Тепло</i>', details: '100% шерсть & хлопок',
    search: 'data:text/plain,invalid', style: null, air: null,
  }
  const html = renderToStaticMarkup(<ProductLink p={product} />)
  expect(html).toContain('&lt;b&gt;свитер&lt;/b&gt;')
  expect(html).toContain('&lt;i&gt;Тепло&lt;/i&gt;')
  expect(html).not.toContain('href=')
})

it('only renders direct links to the selected store', () => {
  const search = 'https://store.example/search'
  expect(safeShopUrl('https://store.example/item/1', search)).toBe(true)
  for (const href of ['//store.example', 'https://other.example', 'https://user@store.example',
    'http://store.example', 'https://store.example:8443', 'invalid']) {
    expect(safeShopUrl(href, search)).toBe(false)
  }
  expect(safeShopUrl('https://store.example/item/1', 'https://user@store.example/search')).toBe(false)
})

it('matches stores by the server directory and checks the primary store against the original link', () => {
  const search = 'https://primary.example/search?q=knit'
  const data = { stores: ['Первый', 'Второй'], marketplace: 'Первый', search }
  expect(matchesStore(data, '', 'https://primary.example/search')).toBe(true)
  expect(matchesStore(data, '', 'https://other.example/search')).toBe(false)
  expect(matchesStore(data, 'Второй', search)).toBe(false)
  const other = { ...data, marketplace: 'Второй', search: 'https://new.example/search' }
  expect(matchesStore(other, 'Второй', search)).toBe(true)
  expect(matchesStore({ ...other, stores: ['Первый'] }, 'Второй', search)).toBe(false)
  expect(matchesStore({ ...other, search: 'data:text/plain,invalid' }, 'Второй', search)).toBe(false)
})

it('names the primary store when the selected catalog fails and preserves the selected shop on success', () => {
  const fallback = 'https://primary.example/search'
  const target = (result: { search: string; marketplace: string } | null | undefined) =>
    searchTarget(result, 'Второй', 'Первый', fallback)
  expect(target(undefined)).toBeNull()
  expect(target(null)).toEqual({ shop: 'Первый', url: fallback })
  const search = 'https://secondary.example/search'
  expect(target({ search, marketplace: 'Второй' })).toEqual({ shop: 'Второй', url: search })
})
