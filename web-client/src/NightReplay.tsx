import { useState } from 'react'
import { Avatar } from './TableShell'
import { RoleFace } from './WerewolfCards'
import type { WwRoleInfo, WwTimelineEvent } from './protocol'

interface Props {
  events: WwTimelineEvent[]
  catalog: WwRoleInfo[]
  nameOf: (id: string | null | undefined) => string
  describe: (event: WwTimelineEvent) => string
}

/**
 * Step-by-step replay of the night. Every step shows where all the cards are after it,
 * and marks who acted, which cards were looked at or swapped, and which ones changed.
 */
export default function NightReplay({ events, catalog, nameOf, describe }: Props) {
  const [index, setIndex] = useState(0)
  if (events.length === 0) return null
  const step = Math.min(index, events.length - 1)
  const event = events[step]
  const previous = step > 0 ? events[step - 1] : null
  const roleName = (id: string) => catalog.find((item) => item.id === id)?.name ?? id
  const sideOf = (id: string) => catalog.find((item) => item.id === id)?.side ?? 'VILLAGE'
  const targets = new Set(event.targets.map((target) => target.id))
  const woke = event.kind === 'WEREWOLVES' ? targets : new Set<string>()
  const centerLabels = ['Left', 'Middle', 'Right']
  // Cards shrink as the table grows, so any player count stays readable.
  const count = events[0].cards.length
  const width = count <= 6 ? 68 : count <= 12 ? 56 : count <= 24 ? 46 : 38
  const compact = width < 46

  function card(role: string, key: string, label: string, flags: { actor?: boolean; target?: boolean; changed?: boolean }, who?: string) {
    const cls = ['tb-nr-card', flags.actor ? 'actor' : '', flags.target ? 'target' : '', flags.changed ? 'changed' : '']
      .filter(Boolean)
      .join(' ')
    return (
      <div key={key} className={cls}>
        <div className="tb-nr-face">
          <RoleFace role={role} name={roleName(role)} side={sideOf(role)} />
          {flags.changed ? <span className="tb-nr-flag">changed</span> : null}
        </div>
        <span className="tb-nr-name">
          {who && !compact ? <Avatar id={who} name={label} className="xs" /> : null}
          {label}
        </span>
      </div>
    )
  }

  return (
    <div className={`tb-nr${compact ? ' compact' : ''}`} style={{ ['--nr-w' as string]: `${width}px` }}>
      <div className="tb-nr-head">
        <button type="button" className="tb-nr-nav" disabled={step === 0} onClick={() => setIndex(step - 1)} aria-label="Previous step">
          ‹
        </button>
        <span className="tb-nr-count">
          Step {step + 1} of {events.length}
        </span>
        <button
          type="button"
          className="tb-nr-nav"
          disabled={step === events.length - 1}
          onClick={() => setIndex(step + 1)}
          aria-label="Next step"
        >
          ›
        </button>
      </div>
      {events.length > 12 ? (
        <div className="tb-nr-bar" aria-hidden="true">
          <span style={{ width: `${((step + 1) / events.length) * 100}%` }} />
        </div>
      ) : (
        <div className="tb-nr-dots" aria-hidden="true">
          {events.map((_, dot) => (
            <button
              key={dot}
              type="button"
              tabIndex={-1}
              className={dot === step ? 'on' : dot < step ? 'past' : ''}
              onClick={() => setIndex(dot)}
            />
          ))}
        </div>
      )}
      <p className="tb-nr-text" aria-live="polite">
        {describe(event)}
      </p>
      <div className="tb-nr-board">
        {event.cards.map((entry, position) => {
          const before = previous?.cards[position]
          return card(
            entry.role,
            entry.seatId,
            nameOf(entry.seatId),
            {
              actor: event.seatId === entry.seatId,
              target: targets.has(entry.seatId) || woke.has(entry.seatId),
              changed: !!before && before.role !== entry.role,
            },
            entry.seatId,
          )
        })}
      </div>
      {event.center.length > 0 ? (
        <>
          <p className="tb-nr-label">Center cards</p>
          <div className="tb-nr-board center">
            {event.center.map((role, position) =>
              card(
                role,
                `c${position}`,
                `${centerLabels[position] ?? `Card ${position + 1}`} card`,
                {
                  target: targets.has(`center:${position}`),
                  changed: !!previous && previous.center[position] !== role,
                },
              ),
            )}
          </div>
        </>
      ) : null}
    </div>
  )
}
