import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useEscape, useFocusTrap } from './dialogHooks'
import type { DrawerKind, InfoTabKind } from './Drawers'
import { Icon } from './Icons'

const AVATAR_COLORS = ['#b5533c', '#3f7f7a', '#7a5a9a', '#c28a2e', '#3f5e8c', '#6f8f4e', '#c4687a', '#8a6a4a']

/** A stable warm color for a seat, so a player keeps the same avatar everywhere. */
export function avatarColor(id: string): string {
  let hash = 0
  for (let i = 0; i < id.length; i += 1) hash = (hash * 31 + id.charCodeAt(i)) >>> 0
  return AVATAR_COLORS[hash % AVATAR_COLORS.length]
}

export function Avatar({ id, name, className = '' }: { id: string; name: string; className?: string }) {
  return (
    <span className={`tb-avatar ${className}`.trim()} style={{ ['--c' as string]: avatarColor(id) }} aria-hidden="true">
      {(name.trim()[0] ?? '?').toUpperCase()}
    </span>
  )
}

const HEART =
  'M12 21C5 15.5 2 12 2 8.5 2 5.5 4.3 3.5 7 3.5c2 0 3.8 1.1 5 3 1.2-1.9 3-3 5-3 2.7 0 5 2 5 5 0 3.5-3 7-10 12.5z'

/** Heart tokens. `newIndex` makes one heart pop in, for the round result. */
export function Pips({ count, max, newIndex = -1 }: { count: number; max: number; newIndex?: number }) {
  return (
    <span className="tb-pips" role="img" aria-label={`${count} of ${max} tokens`}>
      {Array.from({ length: max }, (_, i) => (
        <svg
          key={i}
          viewBox="0 0 24 24"
          className={`tb-pip${i < count ? ' on' : ''}${i === newIndex ? ' new' : ''}`}
          aria-hidden="true"
        >
          <path d={HEART} />
        </svg>
      ))}
    </span>
  )
}

const RING_R = 30
const RING_C = 2 * Math.PI * RING_R

/** Ring around an avatar. With a timer it drains; without one it stays full. */
export function TimerRing({ left, total }: { left: number | null; total: number }) {
  const fraction = left == null ? 1 : Math.max(0, Math.min(1, left / total))
  const urgent = left != null && left <= 10
  return (
    <svg className={urgent ? 'tb-ring urgent' : 'tb-ring'} viewBox="0 0 64 64" aria-hidden="true">
      <circle className="tb-ring-track" cx="32" cy="32" r={RING_R} />
      <circle
        className="tb-ring-bar"
        cx="32"
        cy="32"
        r={RING_R}
        strokeDasharray={RING_C}
        strokeDashoffset={RING_C * (1 - fraction)}
      />
    </svg>
  )
}

/** A bottom sheet in the warm paper style. */
export function Sheet({
  title,
  onClose,
  children,
}: {
  title: string
  onClose: () => void
  children: ReactNode
}) {
  const ref = useRef<HTMLDivElement | null>(null)
  useEscape(onClose)
  useFocusTrap(ref)
  return (
    <div className="tb-layer" role="dialog" aria-modal="true" aria-label={title}>
      <button type="button" className="tb-backdrop" aria-label="Close" tabIndex={-1} onClick={onClose} />
      <div className="tb-sheet" ref={ref}>
        <div className="tb-grab" aria-hidden="true" />
        <div className="tb-sheet-head">
          <h2>{title}</h2>
          <button type="button" className="tb-sheet-close" aria-label="Close" onClick={onClose}>
            <Icon name="close" size={20} />
          </button>
        </div>
        {children}
      </div>
    </div>
  )
}

/** Full-screen result at the end of a round or match. It stays until the phase changes. */
export function ResultSheet({
  eyebrow,
  title,
  className = '',
  children,
}: {
  eyebrow: string
  title: string
  className?: string
  children: ReactNode
}) {
  const ref = useRef<HTMLDivElement | null>(null)
  useEffect(() => {
    ref.current?.focus()
  }, [])
  return (
    <div className="tb-layer tb-result-layer" role="dialog" aria-modal="true" aria-label={title}>
      <div className={`tb-result ${className}`.trim()} ref={ref} tabIndex={-1}>
        <p className="tb-eyebrow">{eyebrow}</p>
        <h2>{title}</h2>
        {children}
      </div>
    </div>
  )
}

export type TableSkin = 'walnut' | 'night'

interface ShellProps {
  skin?: TableSkin
  title: string
  roomId: string
  youAreHost: boolean
  onOpen: (kind: Exclude<DrawerKind, null>) => void
  onOpenInfo: (tab: InfoTabKind) => void
  onLeave: () => void
  /** A strip under the top bar, for reconnecting or errors. */
  banner?: ReactNode
  children: ReactNode
}

/** Full-screen table: a slim top bar and the game below it. */
export default function TableShell({ skin = 'walnut', title, roomId, youAreHost, onOpen, onOpenInfo, onLeave, banner, children }: ShellProps) {
  const [menuOpen, setMenuOpen] = useState(false)

  function pick(kind: Exclude<DrawerKind, null>) {
    setMenuOpen(false)
    onOpen(kind)
  }

  function pickInfo(tab: InfoTabKind) {
    setMenuOpen(false)
    onOpenInfo(tab)
  }

  return (
    <main className={`table-app ${skin}`} id="main-content">
      <header className="tb-top">
        <button type="button" className="tb-icon-btn" aria-label="Menu" onClick={() => setMenuOpen(true)}>
          <Icon name="menu" />
        </button>
        <div className="tb-title">
          <b>{title}</b>
          <span>Room {roomId}</span>
        </div>
        <button type="button" className="tb-icon-btn" aria-label="How to play" onClick={() => onOpenInfo('how')}>
          <Icon name="help" />
        </button>
      </header>
      {banner}
      <div className="tb-body">{children}</div>

      {menuOpen ? (
        <Sheet title="Table menu" onClose={() => setMenuOpen(false)}>
          <div className="tb-menu">
            <button type="button" className="tb-menu-item" onClick={() => pick('players')}>
              <i aria-hidden="true">
                <Icon name="group" size={20} />
              </i>
              {youAreHost ? 'Players and host controls' : 'Players'}
            </button>
            <button type="button" className="tb-menu-item" onClick={() => pick('scores')}>
              <i aria-hidden="true">
                <Icon name="trophy" size={20} />
              </i>
              Scores
            </button>
            <button type="button" className="tb-menu-item" onClick={() => pickInfo('how')}>
              <i aria-hidden="true">
                <Icon name="help" size={20} />
              </i>
              How to play
            </button>
            <button type="button" className="tb-menu-item" onClick={() => pickInfo('rules')}>
              <i aria-hidden="true">
                <Icon name="book" size={20} />
              </i>
              Rules
            </button>
            <button type="button" className="tb-menu-item" onClick={() => pick('theme')}>
              <i aria-hidden="true">
                <Icon name="palette" size={20} />
              </i>
              Theme
            </button>
            <button
              type="button"
              className="tb-menu-item leave"
              onClick={() => {
                setMenuOpen(false)
                onLeave()
              }}
            >
              <i aria-hidden="true">
                <Icon name="logout" size={20} />
              </i>
              Leave room
            </button>
          </div>
        </Sheet>
      ) : null}
    </main>
  )
}
