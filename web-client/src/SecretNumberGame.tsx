import { useEffect, useState } from 'react'
import type { GuessView, PlayerView } from './protocol'
import WhatNow from './WhatNow'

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
  onHowToPlay: () => void
}

/** Position on the 1–100 number line, in percent. */
function linePercent(value: number): number {
  return ((Math.min(100, Math.max(1, value)) - 1) / 99) * 100
}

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
  onHowToPlay,
}: Props) {
  const [value, setValue] = useState(50)

  // Every new round starts the picker again at 50.
  useEffect(() => {
    if (roundState === 'GUESSING') setValue(50)
  }, [roundState])

  const guessed = !!seatId && guessedSeatIds.includes(seatId)
  const canGuess = roundState === 'GUESSING' && !!seatId && !guessed
  const progress =
    players.length > 0 ? Math.round((guessedSeatIds.length / players.length) * 100) : 0

  const whatPhase =
    roundState === 'GUESSING' ? 'Guessing' : roundState === 'REVEALED' ? 'Revealed' : 'Lobby'
  const whatLine =
    roundState === 'GUESSING'
      ? canGuess
        ? 'Pick your guess, then tap Guess.'
        : 'Your guess is in. Waiting for the reveal.'
      : roundState === 'REVEALED'
        ? 'The round is over. See who was closest below.'
        : youAreHost
          ? 'Open the Host panel to start a round.'
          : 'Waiting for the host to start a round.'

  const clamp = (next: number) => Math.min(100, Math.max(1, next))

  return (
    <section className="game secret-number">
      <div className="game-head">
        <h3>Secret Number</h3>
        <button type="button" className="small-btn" onClick={onHowToPlay}>
          How to play
        </button>
      </div>
      <WhatNow phase={whatPhase} line={whatLine} />

      {roundState === 'LOBBY' ? (
        <p className="small">The host picks a secret number from 1 to 100. Everyone guesses one number.</p>
      ) : null}

      {canGuess ? (
        <div className="sn-stage">
          <p className="eyebrow">Your guess</p>
          <p className="sn-value" aria-live="polite">
            {value}
          </p>
          <div className="sn-picker">
            <button
              type="button"
              className="secondary sn-step"
              aria-label="One less"
              disabled={value <= 1}
              onClick={() => setValue((current) => clamp(current - 1))}
            >
              −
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
              className="secondary sn-step"
              aria-label="One more"
              disabled={value >= 100}
              onClick={() => setValue((current) => clamp(current + 1))}
            >
              +
            </button>
          </div>
          <div className="sn-scale" aria-hidden="true">
            <span>1</span>
            <span>50</span>
            <span>100</span>
          </div>
          <button type="button" className="primary" onClick={() => onGuess(value)}>
            Guess {value}
          </button>
        </div>
      ) : null}

      {roundState === 'GUESSING' && !canGuess ? (
        <div className="sn-stage">
          <p className="ok">Your guess is in.</p>
          <div className="progress" aria-hidden="true">
            <span style={{ width: `${progress}%` }} />
          </div>
          <p className="small">
            {guessedSeatIds.length} of {players.length} guessed. Waiting for the host to reveal the
            secret number.
          </p>
        </div>
      ) : null}

      {roundState === 'REVEALED' ? (
        <div className="sn-stage">
          <p className="eyebrow">The secret number was</p>
          <p className="sn-value">{target ?? '—'}</p>
          {target != null ? (
            <>
              <div
                className="sn-line"
                role="img"
                aria-label={`Number line from 1 to 100. Target ${target}. ${guesses
                  .map((guess) => `${guess.name} guessed ${guess.value}`)
                  .join(', ')}.`}
              >
                <span className="sn-track" />
                <span className="sn-target-mark" style={{ left: `${linePercent(target)}%` }} />
                {guesses.map((guess, index) => (
                  <span
                    key={guess.seatId}
                    className={guess.seatId === winnerSeatId ? 'sn-pin closest' : 'sn-pin'}
                    style={{
                      left: `${linePercent(guess.value)}%`,
                      animationDelay: `${120 + index * 70}ms`,
                    }}
                  />
                ))}
              </div>
              <div className="sn-scale" aria-hidden="true">
                <span>1</span>
                <span>50</span>
                <span>100</span>
              </div>
            </>
          ) : null}
          {guesses.length > 0 ? (
            <ul className="players compact">
              {guesses.map((guess, index) => (
                <li
                  key={guess.seatId}
                  className="reveal-item"
                  style={{ animationDelay: `${200 + index * 70}ms` }}
                >
                  <span className="avatar">{guess.name.slice(0, 1).toUpperCase()}</span>
                  <span className="grow">
                    {guess.name}: <strong>{guess.value}</strong>
                    {guess.seatId === winnerSeatId ? ' (closest)' : ''}
                  </span>
                </li>
              ))}
            </ul>
          ) : null}
          {winnerSeatId ? (
            <p className="ok">
              {guesses.find((guess) => guess.seatId === winnerSeatId)?.name ?? 'Winner'} wins the
              round.
            </p>
          ) : null}
        </div>
      ) : null}
    </section>
  )
}
