import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { useEscape, useFocusTrap } from './dialogHooks'
import type { DrawerKind, InfoTabKind } from './Drawers'
import { Icon } from './Icons'
import { AVATAR_COLORS, AVATAR_EMBLEMS, avatarId, parseAvatar, type AvatarChoice } from './avatars'

/**
 * Layout tier for the strip of other players, so any player count fits:
 * up to 5 sit in one row, up to 10 wrap into rows, and more scroll sideways in one row.
 */
function oppsClass(count: number): string {
  return `tb-opps${count > 10 ? ' strip' : count > 5 ? ' dense' : ''}`
}

/**
 * The row of other players. When it scrolls sideways it also works with a mouse:
 * the wheel moves it, and so does dragging, and a thin scrollbar shows on desktops.
 */
export function Opps({ count, children }: { count: number; children: ReactNode }) {
  const ref = useRef<HTMLElement | null>(null)
  useEffect(() => {
    const el = ref.current
    if (!el) return
    const onWheel = (event: WheelEvent) => {
      if (el.scrollWidth <= el.clientWidth || Math.abs(event.deltaY) <= Math.abs(event.deltaX)) return
      el.scrollLeft += event.deltaY
      event.preventDefault()
    }
    let startX = 0
    let startLeft = 0
    let dragging = false
    let moved = false
    const onDown = (event: PointerEvent) => {
      if (event.pointerType !== 'mouse' || el.scrollWidth <= el.clientWidth) return
      dragging = true
      moved = false
      startX = event.clientX
      startLeft = el.scrollLeft
    }
    const onMove = (event: PointerEvent) => {
      if (!dragging) return
      const dx = event.clientX - startX
      if (Math.abs(dx) > 5) moved = true
      if (moved) el.scrollLeft = startLeft - dx
    }
    const onUp = () => {
      dragging = false
    }
    // A drag must not count as a tap on a player.
    const onClick = (event: MouseEvent) => {
      if (moved) {
        event.stopPropagation()
        event.preventDefault()
        moved = false
      }
    }
    el.addEventListener('wheel', onWheel, { passive: false })
    el.addEventListener('pointerdown', onDown)
    window.addEventListener('pointermove', onMove)
    window.addEventListener('pointerup', onUp)
    el.addEventListener('click', onClick, true)
    return () => {
      el.removeEventListener('wheel', onWheel)
      el.removeEventListener('pointerdown', onDown)
      window.removeEventListener('pointermove', onMove)
      window.removeEventListener('pointerup', onUp)
      el.removeEventListener('click', onClick, true)
    }
  }, [])
  return (
    <section ref={ref} className={oppsClass(count)} aria-label="Other players">
      {children}
    </section>
  )
}

/** A stable warm color for a seat, so a player keeps the same avatar everywhere. */
export function avatarColor(id: string): string {
  let hash = 0
  for (let i = 0; i < id.length; i += 1) hash = (hash * 31 + id.charCodeAt(i)) >>> 0
  return AVATAR_COLORS[hash % AVATAR_COLORS.length]
}

/** What each seat chose as an avatar, by seat id. Seats that chose nothing get their initial. */
export const AvatarsContext = createContext<Record<string, string | null | undefined>>({})

export function Avatar({ id, name, className = '' }: { id: string; name: string; className?: string }) {
  const chosen = parseAvatar(useContext(AvatarsContext)[id])
  return (
    <span
      className={`tb-avatar ${className}`.trim()}
      style={{ ['--c' as string]: chosen ? AVATAR_COLORS[chosen.color] : avatarColor(id) }}
      aria-hidden="true"
    >
      {chosen ? <Icon name={chosen.emblem} size={22} className="tb-avatar-emblem" /> : (name.trim()[0] ?? '?').toUpperCase()}
    </span>
  )
}

/** Pick a color and an emblem. Used on the join screen and in the Players sheet. */
export function AvatarPicker({ value, onChange }: { value: string; onChange: (id: string) => void }) {
  const choice: AvatarChoice = parseAvatar(value) ?? { color: 0, emblem: AVATAR_EMBLEMS[0] }
  return (
    <div className="tb-picker">
      <div className="tb-picker-top">
      <div className="tb-picker-preview">
        <span className="tb-avatar big" style={{ ['--c' as string]: AVATAR_COLORS[choice.color] }} aria-hidden="true">
          <Icon name={choice.emblem} size={36} />
        </span>
      </div>
      <div className="tb-picker-colors" role="radiogroup" aria-label="Avatar color">
        {AVATAR_COLORS.map((color, index) => (
          <button
            key={color}
            type="button"
            role="radio"
            aria-checked={index === choice.color}
            aria-label={`Color ${index + 1}`}
            className={index === choice.color ? 'tb-swatch on' : 'tb-swatch'}
            style={{ ['--c' as string]: color }}
            onClick={() => onChange(avatarId({ ...choice, color: index }))}
          />
        ))}
      </div>
      </div>
      <div className="tb-picker-emblems" role="radiogroup" aria-label="Avatar emblem">
        {AVATAR_EMBLEMS.map((emblem) => (
          <button
            key={emblem}
            type="button"
            role="radio"
            aria-checked={emblem === choice.emblem}
            aria-label={emblem}
            className={emblem === choice.emblem ? 'tb-emblem on' : 'tb-emblem'}
            onClick={() => onChange(avatarId({ ...choice, emblem }))}
          >
            <Icon name={emblem} size={24} />
          </button>
        ))}
      </div>
    </div>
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

export type TableSkin = 'walnut' | 'night' | 'plum'

interface ShellProps {
  skin?: TableSkin
  title: string
  roomId: string
  youAreHost?: boolean
  onOpen: (kind: Exclude<DrawerKind, null>) => void
  onOpenInfo: (tab: InfoTabKind) => void
  onLeave: () => void
  /** A strip under the top bar, for reconnecting or errors. */
  banner?: ReactNode
  children: ReactNode
}

/** Full-screen table: a slim top bar and the game below it. */
export default function TableShell({ skin = 'walnut', title, roomId, onOpen, onOpenInfo, onLeave, banner, children }: ShellProps) {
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
                <Icon name="person" size={20} />
              </i>
              Profile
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
            <button type="button" className="tb-menu-item" onClick={() => pick('settings')}>
              <i aria-hidden="true">
                <Icon name="settings" size={20} />
              </i>
              Settings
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
