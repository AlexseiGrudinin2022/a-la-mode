import { PHOTO } from './constants'
import { useEffect, useRef, useState, type PointerEvent } from 'react'
import type { Projection } from './api'
import { Eraser, Scan, Undo2, Brush } from 'lucide-react'

type Point = { x: number; y: number }
type Props = {
  original: string
  projection?: Projection
  source: string
  erase: boolean
  cancel: () => void
  apply: (file: Blob) => void
}

export function PhotoTool({ source, original, projection, erase, cancel, apply }: Props) {
  const area = useRef<HTMLCanvasElement>(null)
  const drag = useRef<Point | null>(null)
  const [restore, paint] = useState(false)
  const [pattern, setPattern] = useState<CanvasPattern>()
  const [radius, setRadius] = useState<number>(PHOTO.brushInitial)
  const [error, setError] = useState('')
  const [ready, setReady] = useState(false)
  const [modified, setModified] = useState(false)
  const last = useRef<ImageData[]>([])
  const image = useRef(new Image())
  const box = useRef<number[]>([])

  useEffect(() => {
    const img = image.current
    img.onload = () => {
      const canvas = area.current
      if (!canvas) return
      canvas.width = img.naturalWidth
      canvas.height = img.naturalHeight
      canvas.getContext('2d')!.drawImage(img, 0, 0)
      setReady(true)
    }
    img.onerror = () => setError('Снимок не открылся. Попробуйте выбрать фото ещё раз.')
    img.src = source
    return () => {
      img.onload = null
      img.onerror = null
    }
  }, [source])

  useEffect(() => {
    if (!projection || !original || !ready || !area.current) return
    const base = new Image()
    const canvas = area.current
    base.onload = () => {
      const layer = document.createElement('canvas')
      layer.width = canvas.width
      layer.height = canvas.height
      const ctx = layer.getContext('2d')!
      ctx.drawImage(base, projection.x, projection.y, projection.width, projection.height)
      setPattern(ctx.createPattern(layer, 'no-repeat') ?? undefined)
    }
    base.src = original
    return () => {
      base.onload = null
    }
  }, [original, projection, ready])

  function draw(event: PointerEvent<HTMLCanvasElement>) {
    if (!ready || !event.isPrimary) return
    const canvas = event.currentTarget
    const ctx = canvas.getContext('2d')!
    const bounds = canvas.getBoundingClientRect()
    const { width: w, height: h } = canvas
    const x = Math.round(Math.max(0, Math.min(w, ((event.clientX - bounds.left) * w) / bounds.width)))
    const y = Math.round(Math.max(0, Math.min(h, ((event.clientY - bounds.top) * h) / bounds.height)))
    if (event.type === 'pointerdown') {
      canvas.setPointerCapture(event.pointerId)
      drag.current = { x, y }
      setError('')
      if (erase) {
        if (last.current.length === 8) last.current.shift()
        last.current.push(ctx.getImageData(0, 0, w, h))
      }
    }
    if (!drag.current) return
    if (erase) {
      ctx.beginPath()
      ctx.moveTo(drag.current.x, drag.current.y)
      ctx.lineTo(x + 0.01, y + 0.01)
      ctx.lineCap = 'round'
      ctx.strokeStyle = restore && pattern ? pattern : '#fff'
      ctx.lineWidth = (radius * w) / bounds.width
      ctx.stroke()
      drag.current = { x, y }
    } else {
      const left = Math.min(x, drag.current.x),
        top = Math.min(y, drag.current.y)
      const width = Math.abs(x - drag.current.x),
        height = Math.abs(y - drag.current.y)
      box.current = [left, top, width, height]
      ctx.drawImage(image.current, 0, 0)
      ctx.fillStyle = 'rgba(20,12,18,.48)'
      ctx.fillRect(0, 0, w, h)
      if (width && height) ctx.drawImage(image.current, left, top, width, height, left, top, width, height)
      ctx.strokeStyle = '#ff619c'
      ctx.lineWidth = (2 * w) / bounds.width
      ctx.strokeRect(left, top, width, height)
    }
    setModified(true)
    if (event.type === 'pointerup') drag.current = null
  }

  function undo() {
    const ctx = area.current!.getContext('2d')!
    const prev = last.current.pop()
    if (prev) ctx.putImageData(prev, 0, 0)
    else ctx.drawImage(image.current, 0, 0)
    setModified(last.current.length > 0)
    setError('')
  }

  function send() {
    let result = area.current!
    if (!erase) {
      const [x, y, w, h] = box.current
      if (!w || !h || Math.min(w, h) < PHOTO.cropMin) {
        setError('Выделите область побольше.')
        return
      }
      result = document.createElement('canvas')
      const scale = Math.max(1, PHOTO.minSide / Math.min(w, h))
      result.width = Math.round(w * scale)
      result.height = Math.round(h * scale)
      result.getContext('2d')!.drawImage(image.current, x, y, w, h, 0, 0, result.width, result.height)
    }
    result.toBlob((blob) => (blob ? apply(blob) : setError('Не удалось подготовить снимок.')), 'image/png')
  }

  return (
    <section className="stack photoTool">
      <p>
        {erase
          ? restore
            ? 'Проведите по краю вещи, чтобы вернуть детали с исходного снимка.'
            : 'Проведите по лишним деталям, чтобы стереть их с фото.'
          : 'Проведите от одного угла вещи до другого. Оставьте в рамке только нужный предмет.'}
      </p>
      {pattern && (
        <div className="row brushMode">
          <button className="pill grow" aria-pressed={!restore} onClick={() => paint(false)}>
            <Eraser size={16} />
            Ластик
          </button>
          <button className="pill grow" aria-pressed={restore} onClick={() => paint(true)}>
            <Brush size={16} />
            Восстановить
          </button>
        </div>
      )}
      <canvas
        aria-label={erase ? (restore ? 'Восстановление' : 'Ластик') : 'Выделение вещи'}
        ref={area}
        onPointerDown={draw}
        onPointerMove={draw}
        onPointerUp={draw}
        onPointerCancel={() => {
          drag.current = null
        }}
      />
      {erase && (
        <div className="row">
          {restore ? <Brush size={19} /> : <Eraser size={19} />}
          <input
            className="grow"
            type="range"
            min={PHOTO.brushMin}
            max={PHOTO.brushMax}
            value={radius}
            aria-label={restore ? 'Размер кисти' : 'Размер ластика'}
            onChange={(e) => setRadius(Number(e.target.value))}
          />
          <button className="btn" disabled={!modified} onClick={undo}>
            <Undo2 />
            Отменить
          </button>
        </div>
      )}
      {error && <p role="alert">{error}</p>}
      <div className="row">
        <button className="btn" onClick={cancel}>
          Назад
        </button>
        <button className="btn grow dark" disabled={!modified} onClick={send}>
          {erase ? (
            'Применить'
          ) : (
            <>
              <Scan />
              Выделить вещь
            </>
          )}
        </button>
      </div>
    </section>
  )
}
