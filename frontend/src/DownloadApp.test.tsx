import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, expect, it, vi } from 'vitest'
import { DownloadApp } from './DownloadApp'

afterEach(() => vi.unstubAllGlobals())

it.each(['Android', 'Windows'])('offers downloads only in the browser on %s', (platform) => {
  const agent = 'Mozilla/5.0 (' + platform + ')'
  vi.stubGlobal('navigator', { userAgent: agent })
  expect(renderToStaticMarkup(<DownloadApp />)).toContain('Загрузить приложение')
  vi.stubGlobal('navigator', { userAgent: agent + ' ALaMode/' + platform })
  expect(renderToStaticMarkup(<DownloadApp />)).toBe('')
})
