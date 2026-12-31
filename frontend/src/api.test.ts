import { afterEach, expect, it, vi } from 'vitest'
import { api, createPurchaseWriter, photo, session, updatePurchase, type Item, type Purchase } from './api'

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

it.each([200, 500])('waits for the purchase update (%i) before deleting', async (status) => {
  let finish!: (response: Response) => void
  const delayed = new Promise<Response>((resolve) => { finish = resolve })
  const request = vi.fn()
    .mockReturnValueOnce(delayed)
    .mockResolvedValueOnce(new Response(null, { status: 204 }))
  vi.stubGlobal('fetch', request)
  const writer = createPurchaseWriter()
  const save = writer.save('scarf', true, true)
  const remove = writer.remove(7)
  await Promise.resolve()
  expect(request).toHaveBeenCalledTimes(1)
  expect(request).toHaveBeenCalledWith('/api/purchases', expect.objectContaining({ method: 'PUT' }))
  finish(Response.json({}, { status }))
  if (status === 500) await expect(save).rejects.toThrow()
  else await save
  await remove
  expect(request).toHaveBeenLastCalledWith('/api/purchases/7', expect.objectContaining({ method: 'DELETE' }))
})

it('uses the confirmed purchase without reloading lists or mutating previous state', async () => {
  const product = (id: string, key: number) => ({ id: key, product: { id }, bought: false }) as Purchase
  const rows = [product('scarf', 2), product('hat', 1)]
  const confirmed = { ...rows[1], bought: true }
  const request = vi.fn().mockResolvedValueOnce(Response.json(confirmed))
  vi.stubGlobal('fetch', request)
  const result = await createPurchaseWriter().save('hat', false, true)
  const updated = updatePurchase(rows, result)
  expect(request).toHaveBeenCalledTimes(1)
  expect(updated).toEqual([rows[0], confirmed])
  expect(rows[1].bought).toBe(false)
  const added = product('bag', 3)
  expect(updatePurchase(updated, added)).toEqual([added, ...updated])
})
