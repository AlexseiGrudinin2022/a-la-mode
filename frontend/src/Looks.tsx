import { ProductLink } from './ProductLink'
import { API_BASE, LIMITS } from './constants'
import { startTransition, useOptimistic, useState } from 'react'
import {
  Bookmark,
  Check,
  Plus,
  RefreshCw,
  ShoppingBag,
  Sparkles,
  Trash2,
  Download,
} from 'lucide-react'
import { eventIcons } from './eventIcons'
import { api, message, type Look, type Product, type Purchase } from './api'
import { Conditions, useWeather, type ForecastProps } from './Weather'
import { Dialog, Generate, useCatalog } from './common'

type Actions = { purchases: Purchase[]; order: (p: Product, bought: boolean) => Promise<void> }

const eventLabel = (events: { id: string; label: string }[], id: string) =>
  events.find((e) => e.id === id)?.label ?? 'Сохранённый образ'

const collage = (look: Look) => API_BASE + 'collages?items=' + look.items.map((i) => i.id).join(',')

function Composition({ look }: { look: Look }) {
  const [failed, fail] = useState(false)
  const cfg = useCatalog()
  return (
    <section className="composition">
      {failed ? (
        <p role="alert">Коллаж недоступен. Обновите гардероб и попробуйте ещё раз.</p>
      ) : (
        <img
          className="lookPicture"
          src={collage(look)}
          alt={'Коллаж · ' + eventLabel(cfg.occasions, look.occasion)}
          onError={() => fail(true)}
        />
      )}
      <div className="outfitInfo">
        <h3>В образе</h3>
        <ul>
          {look.items.map((i) => (
            <li key={i.id}>
              <i style={{ background: cfg.colors.find((c) => c.id === i.color)?.group }} />
              {i.name}
            </li>
          ))}
        </ul>
        <p>{look.tip}</p>
        {!failed && (
          <a
            className="btn"
            download={'a-la-mode-' + (look.occasion || 'look').toLowerCase() + '.png'}
            href={collage(look)}
          >
            <Download />
            Скачать коллаж
          </a>
        )}
      </div>
    </section>
  )
}

export function Purchases({
  purchases: confirmed,
  order,
  remove,
  generate,
}: Actions & { remove: (id: number) => void; generate: () => void }) {
  const [purchases, mark] = useOptimistic(
    confirmed,
    (rows, updated: Purchase) => rows.map((row) => row.id === updated.id ? updated : row),
  )
  function toggle(row: Purchase) {
    startTransition(async () => {
      mark({ ...row, bought: !row.bought })
      await order(row.product, !row.bought)
    })
  }
  return (
    <section className="subpage">
      <div className="row space">
        <h2>
          Покупки <span className="count">{purchases.length}</span>
        </h2>
        <Generate onClick={generate} />
      </div>
      {!purchases.length ? (
        <div className="empty">
          <ShoppingBag size={38} />
          <h3>Список пока пуст</h3>
          <p>Соберите образ и добавьте рекомендации из раздела «Что докупить».</p>
        </div>
      ) : (
        <div className="purchaseList">
          {purchases.map((row) => (
            <article key={row.id} className={'row product ' + (row.bought ? 'bought' : '')}>
              <input
                type="checkbox"
                aria-label={'Куплено — ' + row.product.name}
                checked={row.bought}
                onChange={() => toggle(row)}
              />
              <ProductLink p={row.product} bought={row.bought} />
              <button className="icon danger" onClick={() => remove(row.id)} aria-label="Убрать из покупок">
                <Trash2 />
              </button>
            </article>
          ))}
          <p>В списке сохраняется то, что вы ищете. Предложения обновляются при открытии. Проверьте размер, цену и наличие в магазине.</p>
        </div>
      )}
    </section>
  )
}

export function Saved({
  looks,
  open,
  generate,
}: {
  looks: Look[]
  open: (look: Look) => void
  generate: () => void
}) {
  const cfg = useCatalog()
  return (
    <section className="subpage">
      <div className="row space">
        <h2>
          Мои образы <span className="count">{looks.length}</span>
        </h2>
        <Generate onClick={generate} />
      </div>
      {!looks.length ? (
        <div className="empty">
          <Bookmark size={38} />
          <h3>Сохраните первый образ</h3>
          <p>Выберите событие, соберите комплект и нажмите «Сохранить образ».</p>
        </div>
      ) : (
        <div className="looks">
          {looks.map((l) => (
            <button key={l.id} onClick={() => open(l)} className="saved">
              <img
                loading="lazy"
                className="savedLook"
                alt={l.items.map((i) => i.name).join(', ')}
                src={collage(l)}
              />
              <h3>{eventLabel(cfg.occasions, l.occasion)}</h3>
              <Conditions look={l} />
            </button>
          ))}
        </div>
      )}
    </section>
  )
}

type Props = Actions &
  ForecastProps & {
    saved?: Look
    demo: boolean
    close: () => void
    changeLooks: (update: (looks: Look[]) => Look[]) => void
    add: () => void
  }

export function Stylist({ saved, demo, close, purchases, order, changeLooks, add, city, rememberCity }: Props) {
  const cfg = useCatalog()
  const enabled = cfg.occasions
  const [chosen, select] = useState(saved?.occasion ?? enabled[0]?.id)
  const selected = enabled.find((e) => e.id === chosen) ?? enabled[0]
  const event = saved?.occasion ?? selected?.id
  const weather = !!selected?.weather
  const forecast = useWeather({ city, rememberCity, skip: !!saved || !weather })
  const [variant, setVariant] = useState(0)
  const [look, show] = useState(saved)
  const [busy, wait] = useState(false)
  const [error, setError] = useState('')
  const [confirm, ask] = useState(false)
  const [same, notice] = useState(false)
  async function run(action: () => Promise<void>) {
    wait(true)
    setError('')
    try {
      await action()
    } catch (e) {
      setError(message(e))
    } finally {
      wait(false)
    }
  }
  function generate(n: number) {
    void run(async () => {
      const next = await api<Look>('suggestions', 'POST', {
        occasion: event,
        demo,
        variant: n,
        ...(weather ? forecast.conditions : {}),
      })
      notice(!!look && look.items.map((i) => i.id).join() === next.items.map((i) => i.id).join())
      show(next)
      setVariant(n)
    })
  }
  function save() {
    void run(async () => {
      const result = await api<Look>('looks', 'POST', {
        occasion: event,
        demo,
        season: look!.season,
        temperature: look!.temperature,
        items: look!.items.map((i) => i.id),
      })
      show(result)
      changeLooks((looks) => [result, ...looks])
    })
  }
  function remove() {
    void run(async () => {
      const id = look!.id
      await api('looks/' + id, 'DELETE')
      changeLooks((looks) => looks.filter((entry) => entry.id !== id))
      close()
    })
  }
  return (
    <Dialog
      wide={!!look && !confirm}
      title={confirm ? 'Удалить образ?' : look ? eventLabel(cfg.occasions, event) : 'Куда собираетесь?'}
      close={close}
    >
      {error && <p role="alert">{error}</p>}
      {confirm ? (
        <>
          <p>Все вещи останутся в гардеробе.</p>
          <div className="row">
            <button className="btn grow" onClick={() => ask(false)}>
              Отмена
            </button>
            <button className="btn dark grow" disabled={busy} onClick={remove}>
              Удалить
            </button>
          </div>
        </>
      ) : !look && !selected ? (
        <p>Пока нет доступных событий. Обратитесь к администратору.</p>
      ) : !look ? (
        <>
          <p>{demo ? 'Подбор из демогардероба' : 'Подбор из вашего гардероба'}</p>
          <div className="columns events">
            {enabled.map((o) => {
              const [Icon] = eventIcons[o.icon] ?? eventIcons.STAR
              return (
                <button key={o.id} aria-pressed={event === o.id} disabled={busy} onClick={() => select(o.id)}>
                  <Icon />
                  {o.label}
                </button>
              )
            })}
          </div>
          {weather ? (
            forecast.fields
          ) : (
            <p className="eventNotice">Для этого события сезон и температура не учитываются.</p>
          )}
          <button
            className="btn dark"
            disabled={busy || (weather && forecast.disabled)}
            onClick={() => generate(0)}
          >
            <Sparkles />
            Собрать образ
          </button>
        </>
      ) : (
        <>
          <div className="row space lookWeather">
            <Conditions look={look} />
            {!look.id && (
              <button
                className="link"
                onClick={() => {
                  show(undefined)
                  notice(false)
                }}
              >
                Изменить условия
              </button>
            )}
          </div>
          {!!look.missing.length && (
            <p className="eventNotice" role="status">
              Не хватает обязательных вещей из групп «{look.missing.join('», «')}». Добавьте их в гардероб,
              чтобы сохранить образ.
            </p>
          )}
          {look.items.length ? (
            <>
              <Composition key={collage(look)} look={look} />
              {same && <p role="status">Для этого события пока есть один вариант. Добавьте ещё вещи.</p>}
              <div className="row actions">
                {look.id ? (
                  <>
                    <span className="row">
                      <Check />
                      Образ сохранён
                    </span>
                    <button className="icon danger" aria-label="Удалить образ" onClick={() => ask(true)}>
                      <Trash2 />
                    </button>
                  </>
                ) : (
                  <>
                    <button
                      className="btn"
                      disabled={busy || (weather && forecast.disabled)}
                      onClick={() => generate((variant + 1) % LIMITS.variants)}
                    >
                      <RefreshCw />
                      Другой вариант
                    </button>
                    <button className="btn dark grow" disabled={busy || !!look.missing.length} onClick={save}>
                      <Bookmark />
                      Сохранить образ
                    </button>
                  </>
                )}
              </div>
            </>
          ) : (
            <>
              {look.tip && <p>{look.tip}</p>}
              <p>Пока нет подходящих вещей. Добавьте их в гардероб или посмотрите предложения ниже.</p>
              <button className="btn dark" onClick={add}>
                <Plus />
                Добавить вещь
              </button>
            </>
          )}
          <div className="suggestions">
            <h3>Что докупить</h3>
            {look.suggestions.length === 0 && <p>Для этого образа пока нет рекомендаций.</p>}
            {look.suggestions.map((p) => {
              const added = purchases.some((row) => row.product.id === p.id)
              return (
                <div className="row product" key={p.id}>
                  <ProductLink p={p} />
                  <button className="btn" disabled={added || busy} onClick={() => run(() => order(p, false))}>
                    {added ? <Check /> : <Plus />}
                    {added ? 'В списке' : 'В покупки'}
                  </button>
                </div>
              )
            })}
            {look.suggestions.length > 0 && (
              <small className="offerNote">В магазине проверьте цвет, размер и наличие выбранной модели.</small>
            )}
          </div>
        </>
      )}
    </Dialog>
  )
}
