import { useState } from 'react'
import { Copy, Eye, EyeOff, Pencil, Plus, RotateCcw, Trash2 } from 'lucide-react'
import { message, type Category } from './api'
import { Dialog } from './common'
import { LIMITS } from './constants'
import EventEditor from './EventEditor'
import { eventIcons } from './eventIcons'
import { newEvent, type EventRule, type Offer } from './eventRules'
import './events.css'

type Props = {
  events: EventRule[]
  defaults: EventRule[]
  groups: Category[]
  offers: Offer[]
  limit: number
  save: (events: EventRule[]) => Promise<void>
  back: () => void
  close: () => void
}

export default function EventManager({ events, defaults, groups, offers, limit, save, back, close }: Props) {
  const [draft, edit] = useState<EventRule>()
  const [error, fail] = useState('')
  const [busy, wait] = useState(false)
  const [notice, tell] = useState('')
  const full = events.length >= LIMITS.events

  function open(event?: EventRule) {
    edit(event)
    fail('')
    tell('')
  }
  async function commit(next: EventRule[]) {
    wait(true)
    fail('')
    tell('')
    try {
      await save(next)
      edit(undefined)
      tell('Изменения сохранены')
    } catch (e) {
      fail(message(e))
    } finally {
      wait(false)
    }
  }
  function update(rule: EventRule) {
    return commit(rule.id ? events.map((e) => (e.id === rule.id ? rule : e)) : [...events, rule])
  }
  const exit = () => {
    if (!busy) close()
  }
  if (draft)
    return (
      <EventEditor
        initial={draft}
        events={events}
        groups={groups}
        offers={offers}
        limit={limit}
        error={error}
        busy={busy}
        save={update}
        back={() => open()}
        close={exit}
      />
    )

  return (
    <Dialog wide title="События" back={busy ? undefined : back} close={exit}>
      <div className="eventTools row space">
        <p>
          {events.filter((e) => e.enabled).length} из {events.length} включено
        </p>
        <button
          className="btn dark"
          disabled={busy || full}
          onClick={() => open(newEvent(groups.map((g) => g.id)))}
        >
          <Plus size={18} /> Добавить событие
        </button>
      </div>
      {full && <p>Достигнут предел в {LIMITS.events} события.</p>}
      {error && <p role="alert">{error}</p>}
      {notice && (
        <p role="status" className="adminHint">
          {notice}
        </p>
      )}
      <div className="eventList">
        {events.map((event) => {
          const { id, name, icon, users, enabled } = event
          const Icon = eventIcons[icon][0]
          const Visibility = enabled ? Eye : EyeOff
          return (
            <div key={id} className="eventRow">
              <button
                className="eventTitle"
                aria-label={'Изменить ' + name}
                disabled={busy}
                onClick={() => open(event)}
              >
                <span className="adminGlyph">
                  <Icon />
                </span>
                <span>
                  <strong>
                    {name} <Pencil size={13} aria-hidden />
                  </strong>
                  <small>
                    {!enabled
                      ? 'Скрыто'
                      : users.length
                        ? 'Пользователей · ' + users.length
                        : 'Все пользователи'}
                    {' · '}
                    {event.weather ? 'По погоде' : 'Без погоды'}
                  </small>
                </span>
              </button>
              <button
                className="icon subtle"
                aria-label={(enabled ? 'Скрыть ' : 'Показать ') + name}
                title={enabled ? 'Скрыть' : 'Показать'}
                disabled={busy}
                onClick={() => update({ ...event, enabled: !enabled })}
              >
                <Visibility />
              </button>
              <button
                className="icon subtle"
                disabled={busy || full}
                title="Создать копию"
                aria-label={'Копировать ' + name}
                onClick={() => open({ ...event, id: null, name: '' })}
              >
                <Copy />
              </button>
              <button
                className="icon danger"
                disabled={busy}
                title="Удалить"
                aria-label={'Удалить ' + name}
                onClick={() => {
                  if (confirm('Удалить событие «' + name + '»? Сохранённые образы останутся у владельцев.'))
                    void commit(events.filter((e) => e.id !== id))
                }}
              >
                <Trash2 />
              </button>
            </div>
          )
        })}
      </div>
      <button
        className="row link"
        disabled={busy}
        onClick={() => {
          if (confirm('Заменить все события стандартными? Ваши события и их настройки будут удалены.'))
            void commit(defaults)
        }}
      >
        <RotateCcw size={16} /> Восстановить стандартные события
      </button>
    </Dialog>
  )
}
