import { ArrowUpRight } from 'lucide-react'
import { useEffect, useState } from 'react'
import { api, type Matches, type Product } from './api'

/** Образ и резервная ссылка доступны сразу, даже когда магазин медленно отвечает. */
export function ProductLink({ p, bought = false }: { p: Product; bought?: boolean }) {
  const params = new URLSearchParams({ product: p.id })
  if (p.style) params.set('style', p.style)
  if (p.air) params.set('air', p.air)
  const endpoint = 'purchases/matches?' + params
  const [response, setResponse] = useState<{ endpoint: string; data?: Matches }>()
  const current = response?.endpoint === endpoint ? response : undefined
  const result = bought ? undefined : current?.data
  const choices = result?.choices ?? []

  useEffect(() => {
    if (bought) return
    let active = true
    setResponse(undefined)
    api<Matches>(endpoint).then(
      (data) => active && setResponse({ endpoint, data }),
      () => active && setResponse({ endpoint }),
    )
    return () => { active = false }
  }, [endpoint, bought])

  const shop = result?.marketplace ?? 'Ozon'
  return (
    <div className="productInfo">
      <strong>{p.name}</strong>
      {p.reason && <p>{p.reason}</p>}
      {p.details && <span className="offerDetails">{p.details}</span>}
      {!bought && (
        <div className="marketChoices" aria-live="polite">
          {!current ? (
            <small>Ищем варианты на {shop}…</small>
          ) : !choices.length ? (
            <small>Нет подтверждённых предложений. Откройте поиск и проверьте наличие.</small>
          ) : (
            <>
              <small>
                {result?.neural ? 'Выбор нейросети' : 'Подбор по условиям'}
                {result?.checkedAt && ' · ' + new Date(result.checkedAt).toLocaleTimeString('ru', {
                  hour: '2-digit', minute: '2-digit',
                })}
              </small>
              {choices.map((item) => (
                <a key={item.url} href={item.url} target="_blank" rel="noopener noreferrer">
                  {item.name}
                  <b>
                    {item.price.toLocaleString('ru')} ₽
                    {item.rating != null && <small>★ {item.rating.toLocaleString('ru')}</small>}
                    <ArrowUpRight size={16} />
                  </b>
                </a>
              ))}
            </>
          )}
        </div>
      )}
      <div className="row links">
        <a href={result?.search ?? p.search} target="_blank" rel="noopener noreferrer">
          {choices.length ? 'Найти аналоги' : 'Искать на ' + shop} <ArrowUpRight size={15} />
        </a>
      </div>
    </div>
  )
}
