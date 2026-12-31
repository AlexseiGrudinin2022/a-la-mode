import { renderToStaticMarkup } from 'react-dom/server'
import { expect, it } from 'vitest'
import { ProductLink, safeShopUrl } from './ProductLink'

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
})
