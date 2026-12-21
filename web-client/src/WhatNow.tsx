interface Props {
  /** Short phase name, e.g. "Night" or "Your turn". */
  phase: string
  /** One line on what happens now. */
  line: string
  /** Seconds left on the running timer, or null when no timer runs. */
  secondsLeft?: number | null
  /** Full length of the timer, in seconds. */
  totalSeconds?: number
}

const RADIUS = 17
const CIRCUMFERENCE = 2 * Math.PI * RADIUS
const URGENT_AT = 10

/** "What now?" banner at the top of a game: phase name, one line, and a timer ring when a timer runs. */
export default function WhatNow({ phase, line, secondsLeft, totalSeconds }: Props) {
  const showTimer = secondsLeft != null && totalSeconds != null && totalSeconds > 0
  const left = showTimer ? Math.max(0, Math.min(secondsLeft, totalSeconds)) : 0
  const urgent = showTimer && left <= URGENT_AT
  const offset = showTimer ? CIRCUMFERENCE * (1 - left / totalSeconds) : 0

  return (
    <div className={urgent ? 'what-now urgent' : 'what-now'} role="status" aria-live="polite">
      <div className="what-now-text">
        <p className="eyebrow">What now?</p>
        <p className="what-now-phase" key={phase}>
          {phase}
        </p>
        <p className="what-now-line" key={line}>
          {line}
        </p>
      </div>
      {showTimer ? (
        <span className="wn-ring" aria-hidden="true">
          <svg viewBox="0 0 44 44">
            <circle className="wn-ring-track" cx="22" cy="22" r={RADIUS} />
            <circle
              className="wn-ring-fill"
              cx="22"
              cy="22"
              r={RADIUS}
              strokeDasharray={CIRCUMFERENCE}
              strokeDashoffset={offset}
            />
          </svg>
          <span className="wn-ring-num">{left}</span>
        </span>
      ) : null}
    </div>
  )
}
