import { createContext, useContext, useEffect, useRef, type ReactNode } from 'react'
import { X, Sparkles, ArrowLeft } from 'lucide-react'
import type { Config } from './api'

export const Catalog = createContext<Config | null>(null)
export function useCatalog() {
  return useContext(Catalog)!
}

export function Dialog({
  title,
  close,
  children,
  wide = false,
  back,
}: {
  title: string
  close: () => void
  children: ReactNode
  wide?: boolean
  back?: () => void
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return (
    <dialog
      ref={ref}
      className={wide ? 'wide' : ''}
      aria-label={title}
      onCancel={close}
      onClick={(e) => {
        if (e.target === ref.current) close()
      }}
    >
      <div className="dialogBody">
        <div className="row space">
          {back && (
            <button className="icon subtle" aria-label="Назад" onClick={back}>
              <ArrowLeft />
            </button>
          )}
          <h2 className={back ? 'grow' : ''}>{title}</h2>
          <button className="icon subtle" aria-label="Закрыть" onClick={close}>
            <X />
          </button>
        </div>
        {children}
      </div>
    </dialog>
  )
}

export function Generate({ onClick }: { onClick: () => void }) {
  return (
    <button className="btn dark" onClick={onClick}>
      <Sparkles size={20} />
      Собрать образ
    </button>
  )
}

export function Hero({ generate }: { generate: () => void }) {
  return (
    <section className="hero">
      <div className="heroArt" />
      <svg
        aria-hidden
        className="twinkle"
        fill="none"
        stroke="currentColor"
        strokeWidth="2.4"
        viewBox="0 0 100 90"
      >
        <path d="M42 13Q41 44 14 46Q42 47 43 78Q45 48 70 46Q44 44 42 13Z" />
        <path fill="currentColor" stroke="none" d="M77 2Q76 21 59 22Q76 23 77 41Q78 23 95 22Q78 21 77 2Z" />
      </svg>
      <div className="heroCopy">
        <h1>
          Что надеть <em>сегодня?</em>
        </h1>
        <p>Подберём образ из ваших вещей под любое событие</p>
        <div className="row">
          <Generate onClick={generate} />
          <svg
            aria-hidden
            className="squiggle"
            fill="none"
            strokeWidth="2"
            stroke="currentColor"
            strokeLinecap="round"
            viewBox="0 0 140 58"
          >
            <path d="M134 5C113 46 69 47 70 21C71-2 107 7 81 36C63 56 26 48 6 29M8 47 5 28 24 30" />
          </svg>
        </div>
      </div>
    </section>
  )
}
