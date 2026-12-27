import { LIMITS } from './constants'
import { useState } from 'react'
import { ArrowUp, ArrowDown, Check, Plus, Pencil, Trash2, RotateCcw } from 'lucide-react'
import { api, message, type Category } from './api'
import { Dialog, useCatalog } from './common'
import { icons } from './Closet'

type EditCategory = Omit<Category, 'id'> & { id: string | null }
type Props = {
  close: () => void
  changed: () => Promise<void>
  template?: {
    list: Category[]
    defaults: Category[]
    back: () => void
    save: (list: EditCategory[]) => Promise<void>
  }
}
export default function Categories({ close, changed, template }: Props) {
  const cfg = useCatalog()
  const list = template?.list ?? cfg.categories
  const [draft, setDraft] = useState<EditCategory>()
  const [removing, remove] = useState<Category>()
  const [reset, askReset] = useState(false)
  const [busy, wait] = useState(false)
  const [error, fail] = useState('')
  const [notice, tell] = useState('')
  function cancel() {
    setDraft(undefined)
    remove(undefined)
    askReset(false)
    fail('')
    tell('')
  }
  async function save(next: EditCategory[], inherited = false) {
    wait(true)
    fail('')
    tell('')
    try {
      if (template) await template.save(next)
      else {
        await api('categories', 'PUT', { version: cfg.folderVersion, inherited, categories: next })
        await changed()
      }
      cancel()
      tell('Категории сохранены')
    } catch (e) {
      fail(message(e))
    } finally {
      wait(false)
    }
  }
  function move(index: number, delta: number) {
    const rows = [...list]
    rows.splice(index + delta, 0, ...rows.splice(index, 1))
    void save(rows)
  }
  function commit(row: EditCategory) {
    const next: EditCategory[] = list.map((c) =>
      c.id === row.id ? row : { ...c, kinds: c.kinds.filter((k) => !row.kinds.includes(k)) },
    )
    if (!row.id) next.push(row)
    void save(next)
  }
  const editing = !!draft || !!removing || reset
  const title = draft
    ? draft.id
      ? 'Изменить категорию'
      : 'Новая категория'
    : removing
      ? 'Удалить категорию?'
      : reset
        ? 'Вернуть категории?'
        : template
          ? 'Категории по умолчанию'
          : 'Мои категории'
  const transfers = cfg.kinds.filter(
    (k) => draft?.kinds.includes(k.id) && list.some((c) => c.id !== draft.id && c.kinds.includes(k.id)),
  )
  return (
    <Dialog
      wide
      key={title}
      title={title}
      close={() => {
        if (!busy) close()
      }}
      back={editing ? cancel : template?.back}
    >
      {error && <p role="alert">{error}</p>}
      {removing || reset ? (
        <>
          <p>
            {removing
              ? 'Категория «' + removing.name + '» исчезнет из списка.'
              : template
                ? 'Восстановятся семь исходных категорий приложения.'
                : 'Ваш список заменится текущим шаблоном администратора.'}{' '}
            Вещи и образы сохранятся. Для удалённых папок снова будет действовать распределение по типу.
          </p>
          <div className="row">
            <button className="btn grow" onClick={cancel}>
              Отмена
            </button>
            <button
              className="btn dark grow"
              disabled={busy}
              onClick={() =>
                removing
                  ? save(list.filter((c) => c.id !== removing.id))
                  : save(template?.defaults ?? [], true)
              }
            >
              {removing ? 'Удалить' : 'Восстановить'}
            </button>
          </div>
        </>
      ) : draft ? (
        <form
          className="stack folderForm"
          onSubmit={(e) => {
            e.preventDefault()
            void commit(draft)
          }}
        >
          <label>
            Название категории
            <input
              required
              maxLength={LIMITS.label}
              placeholder="Например, Спорт"
              value={draft.name}
              onChange={(e) => setDraft({ ...draft, name: e.target.value })}
            />
          </label>
          <div>
            <h3>Значок</h3>
            <div className="folderIcons">
              {Object.entries(icons).map(([id, [label, icon]]) => (
                <button
                  type="button"
                  className="icon"
                  aria-label={'Значок ' + label}
                  key={id}
                  aria-pressed={draft.icon === id}
                  onClick={() => setDraft({ ...draft, icon: id })}
                >
                  {icon}
                </button>
              ))}
            </div>
          </div>
          <div>
            <h3>Распределять автоматически</h3>
            <p>Выберите типы вещей или оставьте список пустым для ручного наполнения.</p>
            <div className="folderChips">
              {cfg.kinds.map((k) => {
                const on = draft.kinds.includes(k.id)
                return (
                  <button
                    className="pill"
                    type="button"
                    key={k.id}
                    aria-pressed={on}
                    onClick={() =>
                      setDraft({
                        ...draft,
                        kinds: on ? draft.kinds.filter((id) => id !== k.id) : [...draft.kinds, k.id],
                      })
                    }
                  >
                    {on && <Check />}
                    {k.label}
                  </button>
                )
              })}
            </div>
          </div>
          {transfers.length > 0 && (
            <p className="adminHint">
              Перенос из других категорий — {transfers.map((t) => t.label.toLowerCase()).join(', ')}. Ручной
              выбор останется прежним.
            </p>
          )}
          <button className="btn dark" disabled={busy || !draft.name.trim()}>
            Сохранить категорию
          </button>
        </form>
      ) : (
        <>
          <div className="row space catIntro">
            <p>
              {template
                ? 'Для аккаунтов без собственного списка.'
                : cfg.inherited
                  ? 'Сейчас используется шаблон администратора. Изменения создадут ваш личный список.'
                  : 'Эти категории видны только в вашем аккаунте.'}
            </p>
            <button
              className="btn dark"
              disabled={busy}
              onClick={() => {
                cancel()
                setDraft({ name: '', icon: 'FOLDER', id: null, kinds: [] })
              }}
            >
              <Plus />
              Добавить
            </button>
          </div>
          <div className="folderList">
            {list.map((c, i) => (
              <div className="folderLine" key={c.id}>
                <button
                  className="folderLabel"
                  disabled={busy}
                  aria-label={'Изменить ' + c.name}
                  onClick={() => {
                    cancel()
                    setDraft(c)
                  }}
                >
                  <span className="adminGlyph">{icons[c.icon][1]}</span>
                  <span>
                    <strong>{c.name}</strong>
                    <small>
                      {cfg.kinds
                        .filter((k) => c.kinds.includes(k.id))
                        .map((k) => k.label)
                        .join(', ') || 'Вручную'}
                    </small>
                  </span>
                  <Pencil size={15} />
                </button>
                <div className="folderActions">
                  <button
                    className="icon"
                    disabled={busy || i === 0}
                    aria-label={'Выше ' + c.name}
                    onClick={() => move(i, -1)}
                  >
                    <ArrowUp />
                  </button>
                  <button
                    className="icon"
                    disabled={busy || i === list.length - 1}
                    aria-label={'Ниже ' + c.name}
                    onClick={() => move(i, 1)}
                  >
                    <ArrowDown />
                  </button>
                  <button
                    className="icon danger"
                    disabled={busy}
                    aria-label={'Удалить ' + c.name}
                    onClick={() => {
                      cancel()
                      remove(c)
                    }}
                  >
                    <Trash2 />
                  </button>
                </div>
              </div>
            ))}
          </div>
          {!list.length && <p>Все вещи доступны в общем списке.</p>}
          <div className="row space catIntro">
            <button
              disabled={busy || (!template && cfg.inherited)}
              className="row link"
              onClick={() => {
                cancel()
                askReset(true)
              }}
            >
              <RotateCcw size={16} />
              {template ? 'Исходный список' : 'По умолчанию'}
            </button>
            {notice && <small role="status">{notice}</small>}
          </div>
        </>
      )}
    </Dialog>
  )
}
