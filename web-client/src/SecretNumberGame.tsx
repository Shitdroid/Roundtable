import { useEffect, useState } from 'react'
import type { GuessView, PlayerView } from './protocol'
import { Icon } from './Icons'
import { Avatar, ResultSheet } from './TableShell'

interface Props {
  roundState: string
  seatId: string | null
  players: PlayerView[]
  guessedSeatIds: string[]
  target: number | null
  guesses: GuessView[]
  winnerSeatId: string | null
  youAreHost: boolean
  onGuess: (value: number) => void
  onReveal: () => void
  onNewRound: () => void
}

/** Position on the 1–100 number line, in percent. */
function linePercent(value: number): number {
  return ((Math.min(100, Math.max(1, value)) - 1) / 99) * 100
}

const clamp = (next: number) => Math.min(100, Math.max(1, next))

/** Secret Number on the table: opponents on top, one big number in the middle, one button at the bottom. */
export default function SecretNumberGame({
  roundState,
  seatId,
  players,
  guessedSeatIds,
  target,
  guesses,
  winnerSeatId,
  youAreHost,
  onGuess,
  onReveal,
  onNewRound,
}: Props) {
  const [value, setValue] = useState(50)
  const [sent, setSent] = useState<number | null>(null)

  // Every new round starts the picker again at 50.
  useEffect(() => {
    if (roundState === 'GUESSING') {
      setValue(50)
      setSent(null)
    }
  }, [roundState])

  const nameOf = (id: string) => players.find((p) => p.seatId === id)?.name ?? 'Player'
  const others = players.filter((p) => p.seatId !== seatId)
  const guessed = !!seatId && guessedSeatIds.includes(seatId)
  const canGuess = roundState === 'GUESSING' && !!seatId && !guessed
  const guessedCount = guessedSeatIds.length
  const revealed = roundState === 'REVEALED'

  let statusMain = 'Waiting'
  let statusSub = ''
  if (canGuess) {
    statusMain = 'Your guess'
    statusSub = 'Slide to pick a number from 1 to 100, then lock it in.'
  } else if (roundState === 'GUESSING') {
    statusMain = 'Guess locked in'
    statusSub = `${guessedCount} of ${players.length} guessed. ${
      youAreHost ? 'Reveal when you are ready.' : 'Waiting for the host to reveal.'
    }`
  } else if (revealed) {
    statusMain = 'Round over'
    statusSub = youAreHost ? 'Start the next round when you are ready.' : 'Waiting for the host.'
  }

  const ranked = target == null ? [] : [...guesses].sort((a, b) => Math.abs(a.value - target) - Math.abs(b.value - target))
  const winner = guesses.find((guess) => guess.seatId === winnerSeatId)

  return (
    <div className="tb-game">
      <section className={`tb-opps${others.length > 5 ? ' dense' : ''}`} aria-label="Other players">
        {others.map((p) => {
          const done = guessedSeatIds.includes(p.seatId)
          return (
            <div key={p.seatId} className="tb-opp" aria-label={`${p.name}${done ? ', has guessed' : ''}`}>
              <span className="tb-avatar-wrap">
                <Avatar id={p.seatId} name={p.name} />
                {done ? (
                  <span className="tb-badge ok">
                    <Icon name="check" size={16} />
                  </span>
                ) : null}
              </span>
              <span className="tb-opp-name">{p.name}</span>
            </div>
          )
        })}
      </section>

      <section className="tb-mat tb-sn" aria-label="Table">
        {canGuess ? (
          <>
            <p className="tb-eyebrow-lt">Your guess</p>
            <p className="tb-sn-num" aria-live="polite" key={value}>
              {value}
            </p>
            <div className="tb-sn-picker">
              <button
                type="button"
                className="tb-sn-step"
                aria-label="One less"
                disabled={value <= 1}
                onClick={() => setValue((current) => clamp(current - 1))}
              >
                <Icon name="remove" />
              </button>
              <input
                type="range"
                min={1}
                max={100}
                step={1}
                value={value}
                aria-label="Pick a number from 1 to 100"
                onChange={(event) => setValue(clamp(Number(event.target.value)))}
              />
              <button
                type="button"
                className="tb-sn-step"
                aria-label="One more"
                disabled={value >= 100}
                onClick={() => setValue((current) => clamp(current + 1))}
              >
                <Icon name="add" />
              </button>
            </div>
            <div className="tb-sn-scale" aria-hidden="true">
              <span>1</span>
              <span>50</span>
              <span>100</span>
            </div>
          </>
        ) : (
          <>
            <p className="tb-eyebrow-lt">{revealed ? 'The secret number was' : sent != null ? 'You guessed' : 'Guess locked in'}</p>
            {revealed || sent != null ? (
              <p className="tb-sn-num">{revealed ? (target ?? '—') : sent}</p>
            ) : (
              <Icon name="check" size={96} className="tb-sn-check" />
            )}
            {revealed ? null : (
              <>
                <div className="tb-sn-dots" aria-hidden="true">
                  {players.map((p) => (
                    <span key={p.seatId} className={guessedSeatIds.includes(p.seatId) ? 'on' : ''} />
                  ))}
                </div>
                <p className="tb-hint">
                  {guessedCount} of {players.length} guessed
                </p>
              </>
            )}
          </>
        )}
      </section>

      <section className="tb-dock">
        <div className="tb-status" aria-live="polite">
          {seatId ? (
            <span className="tb-avatar-wrap me">
              <Avatar id={seatId} name={nameOf(seatId)} />
            </span>
          ) : null}
          <span className="tb-status-text">
            {statusMain}
            <small>{statusSub}</small>
          </span>
        </div>
        {canGuess ? (
          <>
            <button
              type="button"
              className="tb-primary"
              onClick={() => {
                setSent(value)
                onGuess(value)
              }}
            >
              Lock in {value}
            </button>
            {youAreHost ? (
              <button type="button" className="tb-link" onClick={onReveal}>
                Reveal the number now
              </button>
            ) : null}
          </>
        ) : roundState === 'GUESSING' && youAreHost ? (
          <button type="button" className="tb-primary" onClick={onReveal}>
            Reveal the number
          </button>
        ) : null}
      </section>

      {revealed && target != null ? (
        <ResultSheet eyebrow="The secret number was" title={String(target)} className="tb-result-num">
          {winner ? (
            <div className="tb-winners">
              <div className="tb-winner">
                <Avatar id={winner.seatId} name={winner.name} className="big" />
                {winner.name}
              </div>
            </div>
          ) : null}
          <p className="tb-sub">{winner ? `${winner.name} was closest and wins the round.` : 'Nobody guessed this round.'}</p>
          <div
            className="tb-line"
            role="img"
            aria-label={`Number line from 1 to 100. Target ${target}. ${guesses
              .map((guess) => `${guess.name} guessed ${guess.value}`)
              .join(', ')}.`}
          >
            <span className="tb-line-track" />
            {guesses.map((guess, index) => (
              <span
                key={guess.seatId}
                className={guess.seatId === winnerSeatId ? 'tb-pin closest' : 'tb-pin'}
                style={{ left: `${linePercent(guess.value)}%`, animationDelay: `${150 + index * 70}ms` }}
              />
            ))}
            <span className="tb-line-target" style={{ left: `${linePercent(target)}%` }} />
          </div>
          <div className="tb-sn-scale dark" aria-hidden="true">
            <span>1</span>
            <span>50</span>
            <span>100</span>
          </div>
          {ranked.length > 0 ? (
            <>
              <p className="tb-eyebrow">Guesses, closest first</p>
              <ul className="tb-standings">
                {ranked.map((guess) => (
                  <li key={guess.seatId}>
                    <Avatar id={guess.seatId} name={guess.name} />
                    <span className="grow">
                      {guess.name}
                      {guess.seatId === winnerSeatId ? <span className="tb-vote-arrow"> closest</span> : null}
                    </span>
                    <b>{guess.value}</b>
                    <span className="tb-miss">{guess.value === target ? 'exact' : `off by ${Math.abs(guess.value - target)}`}</span>
                  </li>
                ))}
              </ul>
            </>
          ) : null}
          {youAreHost ? (
            <div className="tb-result-actions">
              <button type="button" className="tb-primary" onClick={onNewRound}>
                <Icon name="refresh" size={20} style={{ verticalAlign: '-4px', marginRight: 6 }} />
                New round
              </button>
            </div>
          ) : (
            <p className="tb-muted">Waiting for the host to start the next round.</p>
          )}
        </ResultSheet>
      ) : null}
    </div>
  )
}
