import { useEffect, useState } from 'react'
import type { LlCardInfo, LlLastPlayView, LoveLetterView, PlayerView } from './protocol'

interface Props {
  view: LoveLetterView
  seatId: string | null
  players: PlayerView[]
  onPlay: (cardValue: number, targetSeatId?: string, guess?: number) => void
}

function cardInfo(catalog: LlCardInfo[], value: number | null | undefined): LlCardInfo | undefined {
  if (value == null) return undefined
  return catalog.find((card) => card.value === value)
}

/** Simple line art for each Love Letter card. */
function CardArt({ value }: { value: number }) {
  const common = {
    viewBox: '0 0 64 64',
    className: 'card-art',
    'aria-hidden': true,
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 3,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
  }
  switch (value) {
    case 1:
      return (
        <svg {...common}>
          <path d="M32 7 L52 14 V30 C52 43 43 52 32 57 C21 52 12 43 12 30 V14 Z" fill="var(--mint)" />
          <path d="M22 32 L29 39 L42 24" />
        </svg>
      )
    case 2:
      return (
        <svg {...common}>
          <path d="M5 32 C15 17 49 17 59 32 C49 47 15 47 5 32 Z" fill="var(--mint)" />
          <circle cx="32" cy="32" r="8" fill="currentColor" stroke="none" />
          <circle cx="35" cy="29" r="2.5" fill="var(--card)" stroke="none" />
        </svg>
      )
    case 3:
      return (
        <svg {...common}>
          <path d="M32 10 V52" />
          <path d="M14 18 H50" />
          <path d="M14 18 L6 36 H22 Z" fill="var(--mint)" />
          <path d="M50 18 L42 36 H58 Z" fill="var(--mint)" />
          <path d="M22 52 H42" />
        </svg>
      )
    case 4:
      return (
        <svg {...common}>
          <path d="M32 55 C18 46 7 34 7 19 C17 21 26 28 32 38 C38 28 47 21 57 19 C57 34 46 46 32 55 Z" fill="var(--mint)" />
          <path d="M32 55 V38" />
          <path d="M32 38 L13 24" />
          <path d="M32 38 L51 24" />
        </svg>
      )
    case 5:
      return (
        <svg {...common}>
          <path d="M13 38 L10 18 L23 28 L32 13 L41 28 L54 18 L51 38 Z" fill="var(--mint)" />
          <path d="M10 48 C22 57 42 57 54 48" />
          <path d="M54 48 L45 46 M54 48 L48 55" />
        </svg>
      )
    case 6:
      return (
        <svg {...common}>
          <path d="M12 40 L9 17 L23 29 L32 12 L41 29 L55 17 L52 40 Z" fill="var(--mint)" />
          <path d="M12 50 H52" />
          <path d="M20 50 L14 44 M20 50 L14 56" />
          <path d="M44 50 L50 44 M44 50 L50 56" />
        </svg>
      )
    case 7:
      return (
        <svg {...common}>
          <path d="M12 48 L16 19 L26 34 L32 17 L38 34 L48 19 L52 48 Z" fill="var(--mint)" />
          <circle cx="32" cy="11" r="3" fill="currentColor" stroke="none" />
          <path d="M18 54 H46" />
        </svg>
      )
    default:
      return (
        <svg {...common}>
          <path d="M16 14 H48 L59 30 L32 57 L5 30 Z" fill="var(--mint)" />
          <path d="M5 30 H59" />
          <path d="M16 14 L24 30 L32 57 L40 30 L48 14" />
          <path d="M24 30 L32 14 L40 30" />
        </svg>
      )
  }
}

export default function LoveLetterGame({ view, seatId, players, onPlay }: Props) {
  const [selectedCard, setSelectedCard] = useState<number | null>(null)
  const [target, setTarget] = useState<string | null>(null)
  const [guess, setGuess] = useState<number | null>(null)
  const [secondsLeft, setSecondsLeft] = useState<number | null>(view.turnSecondsLeft ?? null)

  const handKey = view.hand.join(',')
  useEffect(() => {
    setSelectedCard(null)
    setTarget(null)
    setGuess(null)
  }, [view.roundNumber, view.phase, view.turnSeatId, handKey])

  // The server sends the seconds left with every view; tick down locally between views.
  useEffect(() => {
    setSecondsLeft(view.phase === 'PLAYING' ? (view.turnSecondsLeft ?? null) : null)
    if (view.phase !== 'PLAYING' || view.turnSecondsLeft == null) return
    const timer = window.setInterval(() => {
      setSecondsLeft((current) => (current == null ? null : Math.max(0, current - 1)))
    }, 1000)
    return () => window.clearInterval(timer)
  }, [view.phase, view.roundNumber, view.turnSeatId, view.turnSecondsLeft])

  const catalog = view.cardCatalog ?? []
  const nameOf = (id: string | null | undefined): string => {
    if (!id) return 'Player'
    return view.seatNames?.[id] ?? players.find((player) => player.seatId === id)?.name ?? 'Player'
  }
  const cardName = (value: number | null | undefined): string => {
    const info = cardInfo(catalog, value)
    if (info) return info.name
    return value == null ? 'Card' : `Card ${value}`
  }
  const cardText = (value: number | null | undefined): string => cardInfo(catalog, value)?.text ?? ''

  const inRound = !!seatId && view.activeSeatIds.includes(seatId)
  const eliminated = !!seatId && view.eliminatedSeatIds.includes(seatId)
  const myTurn = view.phase === 'PLAYING' && view.turnSeatId === seatId && !eliminated
  const forcedCard = catalog.find(
    (card) =>
      view.hand.includes(card.value) &&
      card.forcedByHold.some((other) => view.hand.includes(other)),
  )
  const forcedValue = forcedCard?.value ?? null
  const activeCard =
    selectedCard != null &&
    view.hand.includes(selectedCard) &&
    (forcedValue == null || selectedCard === forcedValue)
      ? selectedCard
      : null

  const activeInfo = cardInfo(catalog, activeCard)
  const needsOpponent = activeInfo?.needsOpponent ?? false
  const needsTarget = activeInfo?.needsTarget ?? false
  const needsGuess = activeInfo?.needsGuess ?? false
  const validTargets = needsTarget
    ? view.activeSeatIds.filter(
        (id) =>
          !view.eliminatedSeatIds.includes(id) &&
          !(needsOpponent && id === seatId) &&
          !(view.protectedSeatIds.includes(id) && id !== seatId),
      )
    : []
  const noTargetAvailable = needsTarget && validTargets.length === 0
  const targetOk = !needsTarget || noTargetAvailable || (target != null && validTargets.includes(target))
  const guessOk = !needsGuess || noTargetAvailable || guess != null
  const canSubmit = activeCard != null && targetOk && guessOk

  function chooseCard(value: number) {
    if (!myTurn) return
    if (forcedValue != null && value !== forcedValue) return
    setSelectedCard(value)
    setTarget(null)
    setGuess(null)
  }

  function submitPlay() {
    if (!canSubmit || activeCard == null) return
    onPlay(
      activeCard,
      needsTarget && target ? target : undefined,
      needsGuess && guess != null ? guess : undefined,
    )
    setSelectedCard(null)
    setTarget(null)
    setGuess(null)
  }

  return (
    <section className="game love-letter">
      <h3>Love Letter</h3>

      {view.phase === 'LOBBY' ? (
        <p className="small">
          Waiting for the host to start a match. 2 to 4 players take part. Extra guests watch.
        </p>
      ) : null}

      {view.phase !== 'LOBBY' && !inRound ? (
        <p className="notice">You are watching this match.</p>
      ) : null}

      {view.activeSeatIds.length > 0 ? (
        <ul className="players compact">
          {view.activeSeatIds.map((id) => {
            const isProtected = view.protectedSeatIds.includes(id)
            const isOut = view.eliminatedSeatIds.includes(id)
            const isTurn = view.phase === 'PLAYING' && view.turnSeatId === id
            const tags = [
              isTurn ? 'turn' : '',
              isProtected ? 'protected' : '',
              isOut ? 'out' : '',
            ].filter(Boolean)
            return (
              <li key={id}>
                <span className="avatar">{nameOf(id).slice(0, 1).toUpperCase()}</span>
                <span className="grow">
                  {nameOf(id)}
                  {id === seatId ? ' (you)' : ''}
                  {tags.length > 0 ? <span className="tags"> · {tags.join(' · ')}</span> : null}
                </span>
                <span className="chip">
                  {view.tokens[id] ?? 0}/{view.tokenTarget}
                </span>
              </li>
            )
          })}
        </ul>
      ) : null}

      {view.phase !== 'LOBBY' ? (
        <p className="small">
          Round {view.roundNumber} · Deck: {view.deckCount} cards
          {view.setAsideCards.length > 0
            ? ` · Set aside: ${view.setAsideCards.map((value) => cardName(value)).join(', ')}`
            : ''}
        </p>
      ) : null}

      {view.phase === 'PLAYING' ? (
        <>
          <p className={myTurn ? 'ok' : 'small'}>
            {myTurn
              ? 'Your turn. Choose a card to play.'
              : inRound
                ? `Waiting for ${nameOf(view.turnSeatId)}.`
                : `Watching ${nameOf(view.turnSeatId)}’s turn.`}
            {secondsLeft != null ? (
              <span className={secondsLeft <= 10 ? 'timer urgent' : 'timer'}> · {secondsLeft}s left</span>
            ) : null}
          </p>
          {secondsLeft != null && secondsLeft <= 10 ? (
            <p className="small">Time is almost up. When the timer reaches 0, a random legal move is played.</p>
          ) : null}

          {view.lastPlay ? (
            <p className="last-play">{describeLastPlay(view.lastPlay, nameOf, cardName)}</p>
          ) : null}

          {inRound && !eliminated && view.hand.length > 0 ? (
            <div className="hand">
              {!myTurn ? <p className="field">Your card</p> : null}
              <div className="hand-cards">
                {view.hand.map((value, index) => {
                  const disabled = !myTurn || (forcedValue != null && value !== forcedValue)
                  const selected = activeCard === value
                  return (
                    <button
                      key={`${value}-${index}`}
                      type="button"
                      className={selected ? 'card-btn selected' : !myTurn ? 'card-btn held' : 'card-btn'}
                      onClick={() => chooseCard(value)}
                      disabled={disabled}
                    >
                      <span className="card-name">{cardName(value)}</span>
                      <CardArt value={value} />
                      <span className="card-text">{cardText(value)}</span>
                    </button>
                  )
                })}
              </div>
              {myTurn && forcedCard ? (
                <p className="small">
                  You hold the {forcedCard.name} with the{' '}
                  {forcedCard.forcedByHold.map((value) => cardName(value)).join(' or ')}. You must play
                  the {forcedCard.name}.
                </p>
              ) : null}

              {myTurn && activeCard != null ? (
                <div className="play-panel">
                  <p className="small">{cardText(activeCard)}</p>
                  {needsTarget ? (
                    <div>
                      <p className="field">Choose a target</p>
                      {validTargets.length === 0 ? (
                        <p className="notice">No player can be chosen. This card is discarded with no effect.</p>
                      ) : (
                        <div className="choices">
                          {validTargets.map((id) => (
                            <button
                              key={id}
                              type="button"
                              className={target === id ? 'choice selected' : 'choice'}
                              onClick={() => setTarget(id)}
                            >
                              {nameOf(id)}
                              {id === seatId ? ' (you)' : ''}
                            </button>
                          ))}
                        </div>
                      )}
                    </div>
                  ) : null}
                  {needsGuess && validTargets.length > 0 ? (
                    <div>
                      <p className="field">Name a card (not Guard)</p>
                      <div className="choices">
                        {[2, 3, 4, 5, 6, 7, 8].map((value) => (
                          <button
                            key={value}
                            type="button"
                            className={guess === value ? 'choice selected' : 'choice'}
                            onClick={() => setGuess(value)}
                          >
                            {cardName(value)}
                          </button>
                        ))}
                      </div>
                    </div>
                  ) : null}
                  <div className="row">
                    <button
                      type="button"
                      className="secondary"
                      onClick={() => {
                        setSelectedCard(null)
                        setTarget(null)
                        setGuess(null)
                      }}
                    >
                      Cancel
                    </button>
                    <button type="button" className="primary" disabled={!canSubmit} onClick={submitPlay}>
                      Play {cardName(activeCard)}
                    </button>
                  </div>
                </div>
              ) : null}
            </div>
          ) : null}

          {view.peeks.length > 0 ? (
            <div className="notes">
              <h3>Your private notes</h3>
              <ul className="players compact">
                {view.peeks.map((peek) => (
                  <li key={peek.targetSeatId}>
                    <span className="grow">
                      {nameOf(peek.targetSeatId)}: <strong>{cardName(peek.cardValue)}</strong>
                    </span>
                    <span className="small">last seen</span>
                  </li>
                ))}
              </ul>
              <p className="small">A hand can change later, so a note may be out of date.</p>
            </div>
          ) : null}

          {view.discardPile.length > 0 ? (
            <p className="small">
              Discards:{' '}
              {view.discardPile.map((card) => `${nameOf(card.seatId)} ${cardName(card.cardValue)}`).join(' · ')}
            </p>
          ) : null}
        </>
      ) : null}

      {view.phase === 'ROUND_OVER' || view.phase === 'MATCH_OVER' ? (
        <>
          {view.roundWinnerSeatIds.length > 0 ? (
            <p className="ok">
              {view.roundWinnerSeatIds.map(nameOf).join(' and ')}{' '}
              {view.roundWinnerSeatIds.length > 1 ? 'each win' : 'wins'} round {view.roundNumber} and{' '}
              {view.roundWinnerSeatIds.length > 1 ? 'gain' : 'gains'} 1 token.
            </p>
          ) : null}
          <p className="small">
            {view.roundEndReason === 'DECK_EMPTY'
              ? 'The deck ran out. Highest card in hand wins. Ties use the highest total of discarded cards.'
              : 'Only one player was left in the round.'}
          </p>
          {view.revealedHands.length > 0 ? (
            <ul className="players compact">
              {view.revealedHands.map((card) => (
                <li key={card.seatId}>
                  <span className="avatar">{nameOf(card.seatId).slice(0, 1).toUpperCase()}</span>
                  <span className="grow">
                    {nameOf(card.seatId)}: {cardName(card.cardValue)}
                  </span>
                </li>
              ))}
            </ul>
          ) : null}
          {view.lastPlay ? (
            <p className="last-play">{describeLastPlay(view.lastPlay, nameOf, cardName)}</p>
          ) : null}
          {view.phase === 'ROUND_OVER' ? (
            <p className="small">Waiting for the host to start the next round.</p>
          ) : null}
          {view.phase === 'MATCH_OVER' && view.matchWinnerSeatId ? (
            <p className="ok">{nameOf(view.matchWinnerSeatId)} wins the match!</p>
          ) : null}
          {view.phase === 'MATCH_OVER' ? (
            <p className="small">Waiting for the host to start a new match.</p>
          ) : null}
        </>
      ) : null}
    </section>
  )
}

function describeLastPlay(
  play: LlLastPlayView,
  nameOf: (id: string | null | undefined) => string,
  cardName: (value: number | null | undefined) => string,
): string {
  const actor = nameOf(play.actorSeatId)
  const target = nameOf(play.targetSeatId)
  switch (play.cardValue) {
    case 1:
      if (!play.targetSeatId) return `${actor} played Guard with no valid target.`
      return `${actor} played Guard on ${target} and guessed ${cardName(play.guessedValue)}. ${
        play.guardHit ? `${target} is out.` : 'Miss.'
      }`
    case 2:
      if (!play.targetSeatId) return `${actor} played Priest with no valid target.`
      return `${actor} played Priest and looked at ${target}’s hand.`
    case 3: {
      if (!play.targetSeatId) return `${actor} played Baron with no valid target.`
      const revealed = play.revealed ?? []
      const mine = revealed.find((card) => card.seatId === play.actorSeatId)?.cardValue
      const theirs = revealed.find((card) => card.seatId === play.targetSeatId)?.cardValue
      const cards = ` ${actor}: ${cardName(mine)}, ${target}: ${cardName(theirs)}.`
      if (play.eliminatedSeatId) {
        return `${actor} played Baron on ${target}.${cards} ${nameOf(play.eliminatedSeatId)} is out.`
      }
      return `${actor} played Baron on ${target}.${cards} Tie, nobody is out.`
    }
    case 4:
      return `${actor} played Handmaid and is protected until their next turn.`
    case 5:
      return `${actor} played Prince on ${target}. ${target} discarded ${cardName(play.discardedCardValue)}.${
        play.eliminatedSeatId
          ? ` ${target} is out.`
          : play.drewReplacement
            ? ` ${target} drew a new card.`
            : ''
      }`
    case 6:
      if (!play.targetSeatId) return `${actor} played King with no valid target.`
      return `${actor} played King on ${target} and traded hands.`
    case 7:
      return `${actor} played Countess.`
    case 8:
      return `${actor} played Princess and is out.`
    default:
      return `${actor} played ${cardName(play.cardValue)}.`
  }
}
