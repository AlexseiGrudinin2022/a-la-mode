import { useEffect, useState, type ReactNode } from 'react'
import { api, message, type Account, type Category, type Option } from './api'
import { Dialog, useCatalog } from './common'
import { LIMITS } from './constants'
import { eventIcons, type EventIcon } from './eventIcons'
import { eventError, mode, setGroup, toggle, type EventRule, type Offer } from './eventRules'

type Fields = { rule: EventRule; patch: (change: Partial<EventRule>) => void }
type Access = { restricted: boolean; restrict: (value: boolean) => void }
type Products = { offers: Offer[]; limit: number }
type Props = Products & {
  groups: Category[]
  initial: EventRule
  events: EventRule[]
  busy: boolean
  error: string
  back: () => void
  close: () => void
  save: (rule: EventRule) => Promise<void>
}
const tabs = ['Основное', 'Состав', 'Покупки', 'Доступ'] as const
const icons = Object.keys(eventIcons) as EventIcon[]

function Check({ value, change, children }: { value: boolean; change: () => void; children: ReactNode }) {
  return (
    <label className="checkLine">
      <input type="checkbox" checked={value} onChange={change} />
      {children}
    </label>
  )
}

function Basics({ rule, patch }: Fields) {
  return (
    <>
      <label>
        Название события
        <input
          maxLength={LIMITS.label}
          value={rule.name}
          placeholder="Например, вернисаж"
          onChange={(e) => patch({ name: e.target.value })}
        />
      </label>
      <div>
        <h3>Значок</h3>
        <div className="eventIcons">
          {icons.map((icon) => {
            const [Icon, name] = eventIcons[icon]
            return (
              <button
                key={icon}
                title={name}
                aria-label={name}
                aria-pressed={rule.icon === icon}
                onClick={() => patch({ icon })}
              >
                <Icon size={20} />
              </button>
            )
          })}
        </div>
      </div>
      <label>
        Совет к образу
        <textarea
          maxLength={LIMITS.eventTip}
          rows={3}
          value={rule.tip}
          placeholder="Что стоит учесть при выборе вещей?"
          onChange={(e) => patch({ tip: e.target.value })}
        />
      </label>
      <Check value={rule.weather} change={() => patch({ weather: !rule.weather })}>
        Учитывать погоду и сезон
      </Check>
      <Check value={rule.enabled} change={() => patch({ enabled: !rule.enabled })}>
        Включить событие
      </Check>
    </>
  )
}

function Choices({
  options,
  values,
  change,
  colors = false,
}: {
  options: Option[]
  values: string[]
  change: (ids: string[]) => void
  colors?: boolean
}) {
  return (
    <div className="eventChoices">
      {options.map(({ id, label, group }) => (
        <button key={id} aria-pressed={values.includes(id)} onClick={() => change(toggle(values, id))}>
          {colors && <i style={{ backgroundColor: group }} />}
          {label}
        </button>
      ))}
    </div>
  )
}

function Composition({ rule, patch, groups }: Fields & { groups: Category[] }) {
  const { styles, colors, kinds } = useCatalog()
  const accessories = groups.find((g) => g.id === 'ACCESSORY')?.kinds ?? []
  const primary = styles.find((s) => s.id === rule.styles[0])
  return (
    <>
      <div>
        <h3>Стиль</h3>
        <Choices options={styles} values={rule.styles} change={(styles) => patch({ styles })} />
        <small>
          {primary ? 'Основной стиль — ' + primary.label : 'Первый выбранный стиль получит приоритет.'}
        </small>
      </div>
      <div>
        <h3>Предпочтительные цвета</h3>
        <Choices colors options={colors} values={rule.colors} change={(colors) => patch({ colors })} />
        <small>Без отметок подходят любые цвета.</small>
      </div>
      <div>
        <h3>Группы вещей</h3>
        <p>Платье заменяет верх и низ. Если обязательной вещи нет, сохранить образ не получится.</p>
        {groups.map(({ id, name }) => (
          <label className="eventGroup" key={id}>
            {name}
            <select
              aria-label={name}
              value={mode(rule, id)}
              onChange={(e) => patch(setGroup(rule, id, e.target.value))}
            >
              <option value="required">Обязательно</option>
              <option value="optional">По желанию</option>
              <option value="off">Не брать</option>
            </select>
          </label>
        ))}
      </div>
      {rule.weather && mode(rule, 'OUTER') === 'optional' && (
        <Check value={rule.layer} change={() => patch({ layer: !rule.layer })}>
          Добавлять верхнюю одежду и при умеренной температуре
        </Check>
      )}
      {mode(rule, 'ACCESSORY') !== 'off' && (
        <div>
          <h3>Аксессуары</h3>
          <Choices
            options={kinds.filter((k) => accessories.includes(k.id))}
            values={rule.accessories}
            change={(accessories) => patch({ accessories })}
          />
          <small>Подберём один из отмеченных видов. Без отметок подойдёт любой.</small>
        </div>
      )}
    </>
  )
}

function Purchases({ rule, patch, limit, offers }: Fields & Products) {
  return (
    <>
      <div>
        <h3>Товары магазинов</h3>
        <p>
          Максимум рекомендаций на образ — {limit}. При автоподборе сначала покажем недостающую одежду,
          затем отмеченные товары в порядке выбора. Скрытые позиции и подходящие вещи из гардероба пропустим.
        </p>
        <small>Свойства вещей, бюджет и общий лимит можно изменить в разделе «Товары магазинов».</small>
      </div>
      <Check value={rule.automatic} change={() => patch({ automatic: !rule.automatic })}>
        Дополнять список автоматически
      </Check>
      <div className="eventChecks">
        {offers.map(({ id, name, enabled }) => (
          <Check
            key={id}
            value={rule.products.includes(id)}
            change={() => patch({ products: toggle(rule.products, id) })}
          >
            <span>
              {name}
              {!enabled && ' · скрыт'}
            </span>
            {rule.products.includes(id) && <b>{rule.products.indexOf(id) + 1}</b>}
          </Check>
        ))}
      </div>
    </>
  )
}

function Audience({ rule, patch, restricted, restrict }: Fields & Access) {
  const [accounts, set] = useState<Account[]>()
  const [error, fail] = useState('')
  const [query, search] = useState('')
  useEffect(() => {
    if (restricted && !accounts)
      api<Account[]>('admin/users')
        .then(set)
        .catch((e) => fail(message(e)))
  }, [restricted, accounts])
  const matches = accounts?.filter((a) => a.login.toLowerCase().includes(query.trim().toLowerCase()))
  return (
    <>
      <div>
        <h3>Кому доступно событие</h3>
        <p>
          Только эти пользователи смогут выбрать событие и собрать для него образ. Администраторы всегда могут
          менять настройки.
        </p>
      </div>
      <div className="eventChoices">
        <button aria-pressed={!restricted} onClick={() => restrict(false)}>
          Всем
        </button>
        <button aria-pressed={restricted} onClick={() => restrict(true)}>
          Выбранным
        </button>
      </div>
      {!rule.enabled && <p className="adminHint">Событие выключено. Включите его на вкладке «Основное».</p>}
      {restricted && (
        <>
          <label>
            Выбрано пользователей · {rule.users.length}
            <input
              type="search"
              value={query}
              placeholder="Найти по логину"
              onChange={(e) => search(e.target.value)}
            />
          </label>
          {!matches ? (
            <p>{error || 'Загружаем пользователей…'}</p>
          ) : !matches.length ? (
            <p>Никого не нашли.</p>
          ) : (
            <div className="eventChecks">
              {matches.map(({ login, id }) => (
                <Check
                  key={id}
                  value={rule.users.includes(id)}
                  change={() => patch({ users: toggle(rule.users, id) })}
                >
                  {login}
                </Check>
              ))}
            </div>
          )}
        </>
      )}
    </>
  )
}

export default function EventEditor({
  initial,
  groups,
  events,
  busy,
  error,
  back,
  close,
  save,
  ...products
}: Props) {
  const [rule, set] = useState(initial)
  const [restricted, restrict] = useState(initial.users.length > 0)
  const [tab, show] = useState<(typeof tabs)[number]>('Основное')
  const [warn, validate] = useState(false)
  const problem = eventError(rule, events, restricted)
  const fields = { rule, patch: (change: Partial<EventRule>) => set({ ...rule, ...change }) }
  return (
    <Dialog
      wide
      title={initial.id ? 'Настроить событие' : 'Новое событие'}
      back={busy ? undefined : back}
      close={close}
    >
      <div className="eventTabs">
        {tabs.map((name) => (
          <button key={name} aria-pressed={tab === name} onClick={() => show(name)}>
            {name}
          </button>
        ))}
      </div>
      <fieldset key={tab} disabled={busy} className="stack adminForm eventPane">
        {tab === 'Основное' && <Basics {...fields} />}
        {tab === 'Состав' && <Composition {...fields} groups={groups} />}
        {tab === 'Покупки' && <Purchases {...fields} {...products} />}
        {tab === 'Доступ' && <Audience {...fields} restricted={restricted} restrict={restrict} />}
      </fieldset>
      {((warn && problem) || error) && <p role="alert">{problem || error}</p>}
      <div className="row space eventFooter">
        <button className="link" disabled={busy} onClick={back}>
          Отмена
        </button>
        <button
          className="btn dark"
          disabled={busy}
          onClick={() => {
            validate(true)
            if (!problem) void save({ ...rule, users: restricted ? rule.users : [] })
          }}
        >
          {busy ? 'Сохраняем…' : 'Сохранить'}
        </button>
      </div>
    </Dialog>
  )
}
