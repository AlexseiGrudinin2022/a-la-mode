import { useState } from 'react'
import { ChevronDown, History } from 'lucide-react'
import { API_BASE } from './constants'
import { api, message } from './api'

type Revision = { number: number; savedAt: string; imported: boolean }
const date = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'short' })

export function PhotoHistory({ photoId }: { photoId: string }) {
  const [rows, setRows] = useState<Revision[]>()
  const [error, setError] = useState('')
  const path = 'photos/' + photoId + '/versions'

  async function load() {
    if (rows) return
    setError('')
    try {
      setRows(await api<Revision[]>(path))
    } catch (e) {
      setError(message(e))
    }
  }

  return (
    <details
      className="photoHistory"
      onToggle={(e) => {
        if (e.currentTarget.open) void load()
      }}
    >
      <summary>
        <History size={17} />
        История фото
        <ChevronDown size={16} />
      </summary>
      {error ? (
        <p role="alert">{error}</p>
      ) : !rows ? (
        <p role="status">Загружаем историю…</p>
      ) : (
        <div className="photoVersions">
          {rows.map((row, index) => (
            <a
              key={row.number}
              href={API_BASE + path + '/' + row.number}
              target="_blank"
              rel="noopener noreferrer"
            >
              <img
                loading="lazy"
                src={API_BASE + path + '/' + row.number}
                alt={'Открыть фото ' + row.number}
              />
              <strong>{index === 0 ? 'Текущее' : 'Версия ' + row.number}</strong>
              <span>
                {row.imported ? 'Перенесено ' : ''}
                {date.format(new Date(row.savedAt))}
              </span>
            </a>
          ))}
        </div>
      )}
    </details>
  )
}
