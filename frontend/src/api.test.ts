import { afterEach, expect, it, vi } from 'vitest'
import { api, photo, session, type Item } from './api'

afterEach(() => vi.unstubAllGlobals())

it('uses the same API prefix for sessions, mutations and photos', async () => {
  const request = vi.fn()
    .mockResolvedValueOnce(Response.json({ account: null, csrf: 'token', registration: true }))
    .mockResolvedValueOnce(new Response(null, { status: 204 }))
  vi.stubGlobal('fetch', request)
  await session()
  await api('auth/logout', 'POST')
  expect(request.mock.calls[0][0]).toBe('/api/auth/session')
  expect(request.mock.calls[1]).toEqual([
    '/api/auth/logout',
    expect.objectContaining({ method: 'POST', headers: { 'X-CSRF-TOKEN': 'token' } }),
  ])
  expect(photo({ photoId: '7' } as Item)).toBe('/api/photos/7')
})
