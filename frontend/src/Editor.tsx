import { API_BASE, LIMITS, PHOTO } from './constants'
import { useEffect, useRef, useState } from 'react'
import { Camera, ImagePlus, LoaderCircle, Trash2, Eraser, Scan, X, Undo2 } from 'lucide-react'
import { api, label, message, photo, type Edit, type Item, type Preview, type Presentation } from './api'
import { PhotoHistory } from './PhotoHistory'
import { PhotoTool } from './PhotoTool'
import { Dialog, useCatalog } from './common'

async function scaled(file: File | HTMLVideoElement) {
  const img =
    file instanceof File
      ? await createImageBitmap(file).catch(() => {
          throw new Error('Не удалось открыть снимок. Выберите JPEG или PNG.')
        })
      : file
  const w = img instanceof ImageBitmap ? img.width : img.videoWidth
  const h = img instanceof ImageBitmap ? img.height : img.videoHeight
  const ratio = Math.min(1, PHOTO.maxSide / Math.max(w, h))
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(w * ratio)
  canvas.height = Math.round(h * ratio)
  const ctx = canvas.getContext('2d')!
  ctx.fillStyle = 'white'
  ctx.fillRect(0, 0, canvas.width, canvas.height)
  ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
  if (img instanceof ImageBitmap) img.close()
  return new Promise<Blob>((resolve, reject) =>
    canvas.toBlob(
      (blob) => {
        if (blob) resolve(blob)
        else reject(new Error('Не удалось подготовить фото.'))
      },
      'image/jpeg',
      PHOTO.jpegQuality,
    ),
  )
}

function LiveCamera({
  capture,
  stop,
}: {
  capture: (video: HTMLVideoElement) => void
  stop: (error?: string) => void
}) {
  const video = useRef<HTMLVideoElement>(null)
  const [ready, setReady] = useState(false)
  const cancel = useRef(stop)
  useEffect(() => {
    let active = true
    let stream: MediaStream | undefined
    const release = () => stream?.getTracks().forEach((t) => t.stop())
    navigator.mediaDevices
      .getUserMedia({
        video: { facingMode: { ideal: 'environment' }, width: { ideal: PHOTO.cameraWidth } },
        audio: false,
      })
      .then((s) => {
        stream = s
        if (active && video.current) video.current.srcObject = s
        else release()
      })
      .catch(() => {
        if (active) cancel.current('Камера недоступна. Проверьте разрешение или выберите файл.')
      })
    return () => {
      active = false
      release()
    }
  }, [])
  return (
    <div className="stack">
      <video muted autoPlay playsInline ref={video} onCanPlay={() => setReady(true)} />
      <div className="row">
        <button className="btn" onClick={() => stop()}>
          Назад
        </button>
        <button className="btn dark grow" disabled={!ready} onClick={() => capture(video.current!)}>
          <Camera />
          Снять
        </button>
      </div>
    </div>
  )
}

type Props = {
  item?: Item
  demo: boolean
  close: () => void
  changed: (remove: boolean, count: number) => Promise<void>
}
const shapes: Partial<Record<string, Presentation[]>> = {
  HOODIE: ['AUTO', 'ZIP', 'PULLOVER', 'CREW'],
  KNIT: ['CREW'],
  TEE: ['TEE'],
  JACKET: ['ZIP'],
}
const shapeNames: Record<Presentation, string> = {
  PHOTO: 'Фото',
  AUTO: 'Авто · по фото',
  ZIP: 'Худи на молнии',
  PULLOVER: 'Худи без молнии',
  CREW: 'Свитшот',
  TEE: 'Футболка',
}
type Entry = {
  lastShape?: Presentation
  projection?: Preview['projection']
  id: string
  preview: string
  fields: Edit
}
function displayed(row: Entry) {
  const { presentation, draft } = row.fields
  if (!presentation || presentation === 'PHOTO') return row.preview
  return draft
    ? API_BASE + 'previews/' + draft + '/image?view=' + presentation
    : row.preview + '?view=' + presentation
}

function entry(v: Preview): Entry {
  return {
    id: v.draft,
    projection: v.projection,
    preview: 'data:image/jpeg;base64,' + v.image,
    fields: {
      name: '',
      presentation: v.kind === 'HOODIE' ? 'AUTO' : 'PHOTO',
      kind: v.kind,
      color: v.color,
      style: 'CASUAL',
      favorite: false,
      draft: v.draft,
    },
  }
}

export default function Editor({ item, demo, close, changed }: Props) {
  const cfg = useCatalog()
  const file = useRef<HTMLInputElement>(null)
  const camera = useRef<HTMLInputElement>(null)
  const [live, setLive] = useState(false)
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  const [confirm, setConfirm] = useState(false)
  const [source, setSource] = useState('')
  const [tool, setTool] = useState<'crop' | 'erase'>()
  const [index, focus] = useState(0)
  const [removed, remember] = useState<Entry[]>([])
  const [entries, setEntries] = useState<Entry[]>(
    item
      ? [
          {
            id: 'current',
            preview: photo(item, 'PHOTO'),
            fields: {
              name: item.name,
              presentation: item.presentation ?? 'PHOTO',
              kind: item.kind,
              categoryId: item.categoryId,
              color: item.color,
              style: item.style,
              favorite: item.favorite,
            },
          },
        ]
      : [],
  )
  const current = entries[index]
  const fields = current?.fields
  const automatic = cfg.categories.find((c) => c.kinds.includes(fields?.kind))?.name ?? 'Все вещи'
  const many = entries.length > 1
  const options = item?.demo ? undefined : shapes[fields?.kind]
  const catalog = !!options && fields?.presentation !== 'PHOTO'
  const expanded = !!source || !!options
  function selectView(view: Presentation) {
    if (view === fields.presentation) return
    setEntries((rows) =>
      rows.map((row, k) =>
        k !== index
          ? row
          : {
              ...row,
              lastShape: view === 'PHOTO' ? row.fields.presentation : view,
              fields: { ...row.fields, presentation: view },
            },
      ),
    )
  }
  const patch = (data: Partial<Edit>) =>
    setEntries((rows) =>
      rows.map((row, k) =>
        k === index
          ? { ...row, lastShape: data.kind ? undefined : row.lastShape, fields: { ...row.fields, ...data } }
          : row,
      ),
    )

  useEffect(
    () => () => {
      if (source) URL.revokeObjectURL(source)
    },
    [source],
  )

  async function process(
    input: File | HTMLVideoElement | Blob,
    method: 'crop' | 'erase' | 'split' = 'split',
  ) {
    setError('')
    setBusy(method === 'split' ? 'Разделяем вещи и убираем фон…' : 'Готовим фотографию…')
    try {
      const data = new FormData()
      const blob = input instanceof File || input instanceof HTMLVideoElement ? await scaled(input) : input
      if (method === 'split') {
        setSource(URL.createObjectURL(blob))
        setEntries(item ? entries.filter((e) => e.id === 'current') : [])
        remember([])
        focus(0)
      }
      data.append('file', blob, 'photo.' + (blob.type === 'image/png' ? 'png' : 'jpg'))
      setLive(false)
      if (method === 'erase') {
        const v = await api<Preview>('previews/retouch', 'POST', data)
        setEntries((rows) =>
          rows.map((row, k) =>
            k !== index
              ? row
              : { ...row, preview: entry(v).preview, fields: { ...row.fields, draft: v.draft } },
          ),
        )
      } else {
        const result =
          method === 'split'
            ? await api<Preview[]>('previews/split', 'POST', data)
            : [await api<Preview>('previews', 'POST', data)]
        const next = result.map((v) => {
          const row = entry(v)
          row.fields.name = item?.name ?? label(cfg.kinds, v.kind)
          if (item) {
            row.fields.style = item.style
            row.fields.categoryId = item.categoryId
            row.fields.favorite = item.favorite
          }
          return row
        })
        if (method === 'crop' && !item) {
          setEntries([...entries, ...next])
          focus(entries.length)
        } else {
          if (next.length || !item) setEntries(next)
          remember([])
          focus(0)
        }
        if (!next.length)
          setError('Не удалось уверенно выделить одежду. Выделите вещь на исходном фото вручную.')
      }
      setTool(undefined)
    } catch (e) {
      setError(message(e))
    } finally {
      setBusy('')
      setLive(false)
    }
  }

  function discard(i: number) {
    remember([...removed, entries[i]])
    setEntries(entries.filter((_, k) => k !== i))
    focus(Math.max(0, i < index ? index - 1 : Math.min(index, entries.length - 2)))
  }
  function restore() {
    setEntries([...entries, removed.at(-1)!])
    remember(removed.slice(0, -1))
    focus(entries.length)
  }
  function select(e: React.ChangeEvent<HTMLInputElement>) {
    const value = e.target.files?.[0]
    if (value) void process(value)
    e.target.value = ''
  }
  function shoot() {
    setError('')
    if (!navigator.mediaDevices?.getUserMedia || navigator.maxTouchPoints > 0) camera.current?.click()
    else setLive(true)
  }
  async function submit(remove = false) {
    setError('')
    setBusy(remove ? 'Удаляем…' : 'Сохраняем…')
    try {
      if (remove) await api('items/' + item!.id, 'DELETE')
      else if (item) await api('items/' + item.id, 'PUT', fields)
      else await api('items/batch', 'POST', { items: entries.map((row) => row.fields) })
      await changed(remove, item ? 1 : entries.length)
    } catch (e) {
      setError(message(e))
      setBusy('')
    }
  }
  const title = confirm
    ? 'Удалить вещь?'
    : tool === 'crop'
      ? 'Выделить вещь'
      : tool === 'erase'
        ? current?.projection
          ? 'Исправить контур'
          : 'Убрать лишнее'
        : item
          ? 'Карточка вещи'
          : many
            ? 'Вещи на фото'
            : 'Добавить вещь'
  const invalid = !item && entries.findIndex((row) => !row.fields.name.trim())
  return (
    <Dialog wide={expanded && !confirm && !live} title={title} close={close}>
      <input type="file" hidden accept="image/*" ref={file} onChange={select} />
      <input type="file" hidden accept="image/*" capture="environment" ref={camera} onChange={select} />
      {error && <p role="alert">{error}</p>}
      {busy ? (
        <div className="empty">
          <LoaderCircle className="spin" />
          {busy}
        </div>
      ) : live ? (
        <LiveCamera
          capture={process}
          stop={(e) => {
            setLive(false)
            setError(e ?? '')
          }}
        />
      ) : confirm ? (
        <>
          <p>
            «{item!.name}», все версии фото и образы с этой вещью будут удалены. Это действие нельзя отменить.
          </p>
          <div className="row">
            <button className="btn grow" onClick={() => setConfirm(false)}>
              Отмена
            </button>
            <button className="btn dark grow" onClick={() => submit(true)}>
              Удалить
            </button>
          </div>
        </>
      ) : tool ? (
        <PhotoTool
          source={tool === 'crop' ? source : current.preview}
          erase={tool === 'erase'}
          original={source}
          projection={tool === 'erase' ? current.projection : undefined}
          cancel={() => {
            setTool(undefined)
            setError('')
          }}
          apply={(blob) => process(blob, tool)}
        />
      ) : (
        <>
          {!item && demo && !source && (
            <p className="note">Новые вещи попадут в личный гардероб. Демопримеры останутся отдельно.</p>
          )}
          {!current && !source && (
            <div className="empty upload">
              <Camera size={42} />
              <strong>Одна или несколько вещей</strong>
              <p>
                Снимите человека в полный рост, не закрывая одежду руками, или разложите вещи с промежутками.
              </p>
            </div>
          )}
          {(many || removed.length > 0) && (
            <div className="batchList">
              <div className="row space">
                <strong>{item ? 'Выберите одно фото' : 'К сохранению · ' + entries.length}</strong>
                {removed.length > 0 && (
                  <button className="link" disabled={entries.length >= LIMITS.batch} onClick={restore}>
                    <Undo2 size={16} />
                    Вернуть
                  </button>
                )}
              </div>
              {many && (
                <p>
                  {item
                    ? 'Остальные предметы не будут добавлены.'
                    : 'Нажмите на вещь для правки. Крестик убирает её из загрузки.'}
                </p>
              )}
              <div className="strip">
                {entries.map((row, i) => (
                  <div className="candidate" key={row.id}>
                    <button
                      type="button"
                      aria-label={'Выбрать ' + (i + 1) + ' · ' + row.fields.name}
                      aria-pressed={i === index}
                      onClick={() => focus(i)}
                    >
                      <img src={displayed(row)} alt="" />
                      <span>{row.fields.name || 'Нет названия'}</span>
                    </button>
                    {(!item || many) && (
                      <button
                        type="button"
                        className="icon exclude"
                        aria-label={'Убрать ' + (i + 1) + ' · ' + row.fields.name}
                        onClick={() => discard(i)}
                      >
                        <X />
                      </button>
                    )}
                  </div>
                ))}
              </div>
            </div>
          )}
          {current && (
            <form
              className="stack"
              onSubmit={(e) => {
                e.preventDefault()
                void submit()
              }}
            >
              <div className={expanded ? 'batchEdit' : 'stack'}>
                <div className="imagePane">
                  {options && (
                    <div className="viewSwitch" role="group" aria-label="Вид в гардеробе">
                      <button type="button" aria-pressed={!catalog} onClick={() => selectView('PHOTO')}>
                        Фото
                      </button>
                      <button
                        type="button"
                        aria-pressed={catalog}
                        onClick={() => {
                          if (!catalog) selectView(current.lastShape ?? options[0])
                        }}
                      >
                        Каталог
                      </button>
                    </div>
                  )}
                  <div className={'photo preview' + (catalog ? ' catalogPreview' : '')}>
                    <img
                      key={current.id + fields.presentation}
                      alt="Предпросмотр"
                      src={displayed(current)}
                      onError={() => {
                        if (catalog) {
                          selectView('PHOTO')
                          setError('Не удалось собрать вид спереди. Показано исходное фото.')
                        }
                      }}
                    />
                  </div>
                  {catalog && (
                    <p className="catalogCaption">
                      Вид спереди по цвету и фактуре фото. Принты и детали могут отличаться.
                    </p>
                  )}
                  {!item?.demo && !catalog && (
                    <button
                      className="btn"
                      type="button"
                      onClick={() => {
                        setError('')
                        setTool('erase')
                      }}
                    >
                      <Eraser />
                      {current.projection ? 'Исправить контур' : 'Убрать лишнее'}
                    </button>
                  )}
                  {item && !item.demo && <PhotoHistory photoId={item.photoId} />}
                </div>
                <div className="stack">
                  <label>
                    Название
                    <input
                      value={fields.name}
                      required
                      maxLength={LIMITS.item}
                      onChange={(e) => patch({ name: e.target.value })}
                    />
                  </label>
                  <div className="columns">
                    <label>
                      Тип вещи
                      <select
                        value={fields.kind}
                        onChange={(e) => {
                          const kind = e.target.value
                          patch({
                            kind,
                            presentation: kind === 'HOODIE' ? 'AUTO' : 'PHOTO',
                            name:
                              fields.name === label(cfg.kinds, fields.kind)
                                ? label(cfg.kinds, kind)
                                : fields.name,
                          })
                        }}
                      >
                        {cfg.kinds.map((k) => (
                          <option key={k.id} value={k.id}>
                            {k.label}
                          </option>
                        ))}
                      </select>
                    </label>
                    <label>
                      Цвет
                      <select value={fields.color} onChange={(e) => patch({ color: e.target.value })}>
                        {cfg.colors.map((c) => (
                          <option key={c.id} value={c.id}>
                            {c.label}
                          </option>
                        ))}
                      </select>
                    </label>
                  </div>
                  {catalog && options && options.length > 1 && (
                    <label>
                      Фасон
                      <select
                        value={fields.presentation}
                        onChange={(e) => selectView(e.target.value as Presentation)}
                      >
                        {options.map((view) => (
                          <option key={view} value={view}>
                            {shapeNames[view]}
                          </option>
                        ))}
                      </select>
                    </label>
                  )}
                  {cfg.categories.length > 0 && (
                    <label>
                      Категория
                      <select
                        value={fields.categoryId ?? ''}
                        onChange={(e) => patch({ categoryId: e.currentTarget.value || null })}
                      >
                        <option value="">Авто · {automatic}</option>
                        {cfg.categories.map((c) => (
                          <option key={c.id} value={c.id}>
                            {c.name}
                          </option>
                        ))}
                      </select>
                    </label>
                  )}
                  <label>
                    Стиль
                    <select value={fields.style} onChange={(e) => patch({ style: e.target.value })}>
                      {cfg.styles.map((s) => (
                        <option key={s.id} value={s.id}>
                          {s.label}
                        </option>
                      ))}
                    </select>
                  </label>
                </div>
              </div>
              {invalid !== false && invalid >= 0 && (
                <button type="button" className="link" onClick={() => focus(invalid)}>
                  Заполните название вещи №{invalid + 1}
                </button>
              )}
              <div className="row">
                {item && (
                  <button
                    type="button"
                    className="icon danger"
                    aria-label="Удалить вещь"
                    onClick={() => setConfirm(true)}
                  >
                    <Trash2 />
                  </button>
                )}
                <button
                  type="submit"
                  className="btn dark grow"
                  disabled={!fields.name.trim() || (invalid !== false && invalid >= 0)}
                >
                  {item
                    ? 'Сохранить изменения'
                    : many
                      ? 'Сохранить все (' + entries.length + ')'
                      : 'Сохранить вещь'}
                </button>
              </div>
            </form>
          )}
          {!item?.demo && (
            <div className="row uploadActions">
              {source && (
                <button
                  className="btn grow"
                  disabled={!item && entries.length >= LIMITS.batch}
                  onClick={() => {
                    setError('')
                    setTool('crop')
                  }}
                >
                  <Scan />
                  Выделить вручную
                </button>
              )}
              <button className={'btn grow ' + (!current && !source ? 'dark' : '')} onClick={shoot}>
                <Camera />
                {source || current ? 'Переснять' : 'Сделать фото'}
              </button>
              <button className="btn grow" onClick={() => file.current?.click()}>
                <ImagePlus />
                Из файла
              </button>
            </div>
          )}
        </>
      )}
    </Dialog>
  )
}
