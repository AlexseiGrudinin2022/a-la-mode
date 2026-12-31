import { useMemo, useState } from 'react'
import {
  Grid2X2,
  Heart,
  Plus,
  Search,
  Shirt,
  ShoppingBag,
  SlidersHorizontal,
  Glasses,
  X,
  Footprints,
  Folder,
  Star,
  Dumbbell,
  Watch,
} from 'lucide-react'
import { type Item, type Option, photo } from './api'
import { Dialog, Hero, useCatalog } from './common'
import { indexCatalog, initial, visible, type Filter } from './filter'

function ClothingIcon({ path }: { path: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinejoin="round"
      strokeLinecap="round"
    >
      <path d={path} />
    </svg>
  )
}
export const icons: Record<string, [string, React.ReactNode]> = {
  UPPER: ['Футболка', <Shirt />],
  LOWER: ['Брюки', <ClothingIcon path="M6 3h12l2 18h-6l-2-12-2 12H4L6 3Zm0 3h12" />],
  DRESS: ['Платье', <ClothingIcon path="M9 2v3L7 7l2 4-5 9q8 3 16 0l-5-9 2-4-2-2V2M9 5q3 3 6 0M9 11h6" />],
  OUTER: [
    'Куртка',
    <ClothingIcon path="m9 3-5 3-2 12 4 1 1-7v9h10v-9l1 7 4-1-2-12-5-3H9Zm0 0 3 7 3-7M12 10v11" />,
  ],
  SHOES: ['Обувь', <Footprints />],
  BAG: ['Сумка', <ShoppingBag />],
  ACCESSORY: ['Очки', <Glasses />],
  FOLDER: ['Папка', <Folder />],
  STAR: ['Звезда', <Star />],
  HEART: ['Сердце', <Heart />],
  SPORT: ['Спорт', <Dumbbell />],
  WATCH: ['Часы', <Watch />],
}

function Select({
  title,
  options,
  value,
  change,
}: {
  title: string
  options: Option[]
  value: string
  change: (v: string) => void
}) {
  return (
    <label>
      {title}
      <select value={value} onChange={(e) => change(e.target.value)}>
        <option value="">Все</option>
        {options.map((o) => (
          <option key={o.id} value={o.id}>
            {o.label}
          </option>
        ))}
      </select>
    </label>
  )
}

function Filters({
  filter,
  apply,
  close,
  group,
  items,
}: {
  filter: Filter
  apply: (v: Filter) => void
  close: () => void
  group: string
  items: Item[]
}) {
  const cfg = useCatalog()
  const [values, set] = useState(filter)
  return (
    <Dialog title="Фильтры" close={close}>
      <Select
        title="Тип вещи"
        options={cfg.kinds.filter(
          (o) => !group || o.group === group || items.some((i) => i.kind === o.id && i.categoryId === group),
        )}
        value={values.kind}
        change={(kind) => set({ ...values, kind })}
      />
      <Select
        title="Цвет"
        options={cfg.colors}
        value={values.color}
        change={(color) => set({ ...values, color })}
      />
      <Select
        title="Стиль"
        options={cfg.styles}
        value={values.style}
        change={(style) => set({ ...values, style })}
      />
      <label>
        Сортировка
        <select value={values.sorting} onChange={(e) => set({ ...values, sorting: e.target.value })}>
          <option value="new">Сначала новые</option>
          <option value="old">Сначала старые</option>
          <option value="name">По названию</option>
        </select>
      </label>
      <div className="row">
        <button className="btn grow" onClick={() => set(initial)}>
          Сбросить
        </button>
        <button className="btn dark grow" onClick={() => apply(values)}>
          Применить
        </button>
      </div>
    </Dialog>
  )
}

type Props = {
  items: Item[]
  fav: boolean
  clearFav: () => void
  edit: (i?: Item) => void
  generate: () => void
  toggle: (i: Item) => void
}
export function Closet({ items, fav, clearFav, edit, generate, toggle }: Props) {
  const cfg = useCatalog()
  const [query, search] = useState('')
  const [group, select] = useState('')
  const [filter, apply] = useState(initial)
  const [filters, open] = useState(false)
  const groups = [{ id: '', name: 'Все вещи', icon: '' }, ...cfg.categories]
  const catalog = useMemo(() => indexCatalog(cfg), [cfg])
  const results = useMemo(
    () => visible(items, catalog, group, query, fav, filter),
    [items, catalog, group, query, fav, filter],
  )
  const changed = Object.keys(initial).some((k) => filter[k as keyof Filter] !== initial[k as keyof Filter])
  const reset = () => {
    clearFav()
    search('')
    select('')
    apply(initial)
  }
  const add = (
    <button className="btn dark add" onClick={() => edit()}>
      <Plus size={21} />
      Добавить вещь
    </button>
  )

  return (
    <>
      <Hero generate={generate} />
      <section>
        <div className="row space toolbar">
          <h2>
            {fav ? 'Избранное' : 'Мой гардероб'} <span className="count">{results.length}</span>
          </h2>
          <div className="row tools">
            <div className="search">
              <Search size={19} />
              <input
                aria-label="Поиск вещей"
                placeholder="Поиск вещей"
                value={query}
                onChange={(e) => search(e.target.value)}
              />
              {query && (
                <button className="icon" aria-label="Очистить поиск" onClick={() => search('')}>
                  <X size={16} />
                </button>
              )}
            </div>
            <button
              className={'btn filters ' + (changed ? 'pink' : '')}
              onClick={() => open(true)}
              aria-label="Фильтры"
            >
              <SlidersHorizontal />
              <span>Фильтры</span>
            </button>
            {add}
          </div>
        </div>
        <div className="categories">
          {groups.map(({ id, name, icon }) => (
            <button
              key={id}
              className="pill"
              aria-pressed={id === group}
              onClick={() => {
                select(id)
                apply({ ...filter, kind: '' })
              }}
            >
              {icon ? (icons[icon]?.[1] ?? <Folder />) : <Grid2X2 />}
              {name}
            </button>
          ))}
        </div>
        {(changed || fav) && (
          <div className="activeFilters">
            {fav ? 'Избранное · ' : ''}
            {changed ? 'Фильтры включены · ' : ''}
            <button className="link" onClick={reset}>
              Сбросить
            </button>
          </div>
        )}
        {results.length ? (
          <div className="items">
            {results.map((i) => {
              const color = catalog.colors.get(i.color)
              return (
                <article className="card" key={i.id}>
                  <button className="cardBody" onClick={() => edit(i)}>
                    <div
                      className={
                        i.presentation && i.presentation !== 'PHOTO' ? 'photo catalogPhoto' : 'photo'
                      }
                    >
                      <img src={photo(i)} alt="" loading="lazy" />
                    </div>
                    <strong>{i.name}</strong>
                    <span className="meta">
                      {color && <i style={{ background: color.group }} />}
                      {color?.label ?? i.color}
                    </span>
                  </button>
                  <button
                    className="icon like"
                    aria-label={'В избранное — ' + i.name}
                    aria-pressed={i.favorite}
                    onClick={() => toggle(i)}
                  >
                    <Heart />
                  </button>
                </article>
              )
            })}
          </div>
        ) : (
          <div className="empty">
            {items.length ? (
              <>
                <Search size={34} />
                <h3>{fav ? 'Здесь пока нет избранных вещей' : 'Вещи не найдены'}</h3>
                <button className="btn" onClick={reset}>
                  Показать все вещи
                </button>
              </>
            ) : (
              <>
                <Shirt size={36} />
                <h3>Добавьте первую вещь</h3>
                <p>Сделайте фото или выберите снимок из галереи.</p>
                {add}
              </>
            )}
          </div>
        )}
      </section>
      {filters && (
        <Filters
          items={items}
          filter={filter}
          group={group}
          apply={(v) => {
            apply(v)
            open(false)
          }}
          close={() => open(false)}
        />
      )}
    </>
  )
}
