import { useState } from 'react'
import { Download, Monitor, Smartphone } from 'lucide-react'
import { Dialog } from './common'
import { API_BASE } from './constants'

const platforms = [
  { name: 'Windows', detail: '64 бита · EXE', file: 'ALaMode.exe', Icon: Monitor },
  { name: 'Android', detail: 'Версия 8 и новее · APK', file: 'ALaMode.apk', Icon: Smartphone },
] as const

export function DownloadApp() {
  const [open, setOpen] = useState(false)
  if (navigator.userAgent.includes('ALaMode/')) return null

  return (
    <>
      <button
        type="button"
        className="downloadApp"
        title="Загрузить приложение"
        aria-label="Загрузить приложение"
        aria-haspopup="dialog"
        onClick={() => setOpen(true)}
      >
        <Download size={18} />
        <span>Загрузить</span>
      </button>
      {open && (
        <Dialog title="Загрузить приложение" close={() => setOpen(false)}>
          <div className="downloadOptions">
            {platforms.map(({ name, detail, file, Icon }) => (
              <a key={file} href={'/download/' + file} target="_blank" rel="noopener noreferrer">
                <span className="platformIcon">
                  <Icon />
                </span>
                <span className="grow">
                  <strong>{name}</strong>
                  <small>{detail}</small>
                </span>
                <Download size={20} />
              </a>
            ))}
          </div>
          <div className="downloadHelp">
            <strong>Адрес для подключения</strong>
            <code>{location.origin + API_BASE.slice(0, -1)}</code>
            {['127.0.0.1', 'localhost', '[::1]'].includes(location.hostname) && (
              <p>На другом устройстве замените {location.hostname} на IP компьютера с гардеробом.</p>
            )}
            <p>Файлы загружаются с GitHub. Для работы нужен включённый сервер À la Mode.</p>
          </div>
        </Dialog>
      )}
    </>
  )
}
