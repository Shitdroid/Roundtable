import { useEffect, useState } from 'react'
import type { LlCardInfo, LlLastPlayView, LoveLetterView, PlayerView } from './protocol'
import ResultOverlay from './ResultOverlay'
import WhatNow from './WhatNow'

// The server's Love Letter turn is 60 seconds (RoomHub.DEFAULT_TURN_MILLIS).
// The view sends only the seconds left, so the ring uses this fixed total.
const LL_TURN_SECONDS = 60

interface Props {
  view: LoveLetterView
  seatId: string | null
  players: PlayerView[]
  onPlay: (cardValue: number, targetSeatId?: string, guess?: number) => void
  youAreHost?: boolean
  onHowToPlay?: () => void
  onNextRound?: () => void
  onNewMatch?: () => void
}

function cardInfo(catalog: LlCardInfo[], value: number | null | undefined): LlCardInfo | undefined {
  if (value == null) return undefined
  return catalog.find((card) => card.value === value)
}

/** Flat art for each Love Letter card. Colors follow the theme accent. */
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
  const soft = { fill: 'var(--accent)', fillOpacity: 0.24 }
  const solid = { fill: 'var(--accent)' }
  switch (value) {
    case 1:
      // Guard: shield and spear.
      return (
        <svg {...common}>
          <path d="M15 54 L43 11" />
          <path d="M44 6 L49 14 L40 14 Z" {...solid} stroke="none" />
          <path d="M24 20 H48 V34 C48 44 42 51 36 54 C30 51 24 44 24 34 Z" {...soft} />
          <path d="M31 35 L35 40 L42 31" />
        </svg>
      )
    case 2:
      // Priest: eye.
      return (
        <svg {...common}>
          <path d="M5 32 C15 17 49 17 59 32 C49 47 15 47 5 32 Z" {...soft} />
          <circle cx="32" cy="32" r="9" {...solid} stroke="none" />
          <circle cx="35" cy="29" r="2.8" fill="var(--card)" stroke="none" />
          <path d="M32 12 V7 M18 16 L15 12 M46 16 L49 12" />
        </svg>
      )
    case 3:
      // Baron: balance scales.
      return (
        <svg {...common}>
          <path d="M32 10 V52" />
          <path d="M14 18 H50" />
          <path d="M14 18 L6 36 H22 Z" {...soft} />
          <path d="M50 18 L42 36 H58 Z" {...soft} />
          <path d="M22 52 H42" />
        </svg>
      )
    case 4:
      // Handmaid: heart.
      return (
        <svg {...common}>
          <path d="M32 54 C20 45 8 34 8 21 C8 13 14 8 21 8 C26 8 30 11 32 15 C34 11 38 8 43 8 C50 8 56 13 56 21 C56 34 44 45 32 54 Z" {...soft} />
          <path d="M19 20 C20 16 24 14 28 15" />
          <circle cx="32" cy="7" r="2.6" {...solid} stroke="none" />
        </svg>
      )
    case 5:
      // Prince: small coronet.
      return (
        <svg {...common}>
          <path d="M14 42 L12 22 L24 31 L32 18 L40 31 L52 22 L50 42 Z" {...soft} />
          <path d="M14 50 H50" />
          <circle cx="32" cy="10" r="3" {...solid} stroke="none" />
        </svg>
      )
    case 6:
      // King: tall crown with a cross.
      return (
        <svg {...common}>
          <path d="M12 44 L10 24 L23 34 L32 18 L41 34 L54 24 L52 44 Z" {...soft} />
          <path d="M32 18 V7 M27 11 H37" />
          <path d="M12 52 H52" />
        </svg>
      )
    case 7:
      // Countess: folding fan.
      return (
        <svg {...common}>
          <path d="M32 54 L10 26 C18 14 46 14 54 26 Z" {...soft} />
          <path d="M32 54 L10 26" />
          <path d="M32 54 L54 26" />
          <path d="M32 54 L21 18" />
          <path d="M32 54 L32 14" />
          <path d="M32 54 L43 18" />
          <circle cx="32" cy="55" r="3.2" {...solid} stroke="none" />
        </svg>
      )
    default:
      // Princess: gem.
      return (
        <svg {...common}>
          <path d="M16 14 H48 L59 30 L32 57 L5 30 Z" {...soft} />
          <path d="M5 30 H59" />
          <path d="M16 14 L24 30 L32 57 L40 30 L48 14" />
          <path d="M24 30 L32 14 L40 30" />
        </svg>
      )
  }
}

/** One short reminder line for each card, shown on the card face. */
const CARD_REMINDER: Record<number, string> = {
  1: 'Guess another player’s card',
  2: 'See another player’s card',
  3: 'Compare hands. Lower card is out',
  4: 'Protected until your next turn',
  5: 'Target discards, then draws again',
  6: 'Trade hands with another player',
  7: 'Play if you hold King or Prince',
  8: 'If you play or discard her, you are out',
}

/** One card face: value corner, art in the center, name banner and short reminder at the bottom. */
function CardFace({ value, name }: { value: number; name: string }) {
  const reminder = CARD_REMINDER[value]
  return (
    <span className="ll-face">
      <span className="ll-corner" aria-hidden="true">
        {value}
      </span>
      <span className="ll-art">
        <CardArt value={value} />
      </span>
      <span className="ll-name">{name}</span>
      {reminder ? <span className="ll-hint">{reminder}</span> : null}
    </span>
  )
}

export default function LoveLetterGame({
  view,
  seatId,
  players,
  onPlay,
  youAreHost = false,
  onHowToPlay,
  onNextRound,
  onNewMatch,
}: Props) {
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
  const selectedValue = selectedCard != null && view.hand.includes(selectedCard) ? selectedCard : null
  // The forced rule only limits play. At other times a player may read either card.
  const activeCard =
    selectedValue != null && (!myTurn || forcedValue == null || selectedValue === forcedValue)
      ? selectedValue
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

  function clearSelection() {
    setSelectedCard(null)
    setTarget(null)
    setGuess(null)
  }

  function chooseCard(value: number) {
    if (myTurn && forcedValue != null && value !== forcedValue) return
    if (selectedCard === value) {
      clearSelection()
      return
    }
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
    clearSelection()
  }

  // A new play changes the discard count and the actor, which remounts the center card and replays the animation.
  const playKey = view.lastPlay
    ? [
        view.roundNumber,
        view.discardPile.length,
        view.lastPlay.actorSeatId,
        view.lastPlay.cardValue,
        view.lastPlay.targetSeatId ?? '',
        view.lastPlay.guessedValue ?? '',
        view.lastPlay.eliminatedSeatId ?? '',
      ].join(':')
    : 'none'
  const showTable = view.phase !== 'LOBBY' && (view.phase === 'PLAYING' || view.lastPlay != null)

  let whatPhase = 'Lobby'
  let whatLine = 'Waiting for the host to start a match.'
  if (view.phase === 'PLAYING') {
    whatPhase = `Round ${view.roundNumber}`
    if (myTurn) {
      whatLine =
        secondsLeft != null && secondsLeft <= 10
          ? 'Time is almost up. At 0 a random legal move is played.'
          : 'Your turn. Tap a card to read it and play it.'
    } else if (inRound) {
      whatLine = `Waiting for ${nameOf(view.turnSeatId)}.`
    } else {
      whatLine = `Watching ${nameOf(view.turnSeatId)} play.`
    }
  } else if (view.phase === 'ROUND_OVER') {
    whatPhase = `Round ${view.roundNumber} over`
    whatLine = 'Waiting for the host to start the next round.'
  } else if (view.phase === 'MATCH_OVER') {
    whatPhase = 'Match over'
    whatLine = 'Waiting for the host to start a new match.'
  }

  const isResult = view.phase === 'ROUND_OVER' || view.phase === 'MATCH_OVER'
  const matchWinner =
    view.phase === 'MATCH_OVER' && view.matchWinnerSeatId ? nameOf(view.matchWinnerSeatId) : null
  const roundWinners = view.roundWinnerSeatIds.map(nameOf)
  const resultTitle = matchWinner
    ? `${matchWinner} wins the match!`
    : roundWinners.length > 1
      ? `${roundWinners.join(' and ')} each win round ${view.roundNumber}.`
      : roundWinners.length === 1
        ? `${roundWinners[0]} wins round ${view.roundNumber}.`
        : `Round ${view.roundNumber} over.`

  return (
    <section className="game love-letter">
      <div className="game-head">
        <h3>Love Letter</h3>
        {onHowToPlay ? (
          <button type="button" className="small-btn" onClick={onHowToPlay}>
            How to play
          </button>
        ) : null}
      </div>
      <WhatNow
        phase={whatPhase}
        line={whatLine}
        secondsLeft={view.phase === 'PLAYING' ? secondsLeft : null}
        totalSeconds={LL_TURN_SECONDS}
      />

      {view.phase === 'LOBBY' ? (
        <p className="small">2 to 4 players take part. Extra guests watch.</p>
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

      {showTable ? (
        <div className="ll-table">
          {view.lastPlay ? (
            <>
              <p className="ll-table-label">{nameOf(view.lastPlay.actorSeatId)} played</p>
              <div className="ll-table-card" key={playKey}>
                <CardFace
                  value={view.lastPlay.cardValue}
                  name={cardName(view.lastPlay.cardValue)}
                />
              </div>
              <p className="ll-table-result" aria-live="polite">
                {describeLastPlay(view.lastPlay, nameOf, cardName)}
              </p>
            </>
          ) : (
            <p className="ll-table-empty">Cards played this round land here.</p>
          )}
        </div>
      ) : null}

      {view.phase === 'PLAYING' ? (
        <>
          {inRound && !eliminated && view.hand.length > 0 ? (
            <div className="hand">
              <p className="field">Your hand</p>
              <div className="hand-cards" role="group" aria-label="Your hand">
                {view.hand.map((value, index) => {
                  const locked = myTurn && forcedValue != null && value !== forcedValue
                  const selected = activeCard === value
                  return (
                    <button
                      key={`${value}-${index}`}
                      type="button"
                      className={`ll-card-btn${selected ? ' selected' : ''}${locked ? ' locked' : ''}`}
                      onClick={() => chooseCard(value)}
                      disabled={locked}
                      aria-pressed={selected}
                      aria-label={`${cardName(value)}, value ${value}`}
                    >
                      <CardFace value={value} name={cardName(value)} />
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

              {activeCard != null ? (
                <div className="play-panel ll-detail">
                  <p className="field">
                    {cardName(activeCard)}
                    <span className="ll-value-pill">{activeCard}</span>
                  </p>
                  <p className="small">{cardText(activeCard)}</p>
                  {myTurn ? (
                    <>
                      {needsTarget ? (
                        <div>
                          <p className="field">Choose a target</p>
                          {validTargets.length === 0 ? (
                            <p className="notice">
                              No player can be chosen. This card is discarded with no effect.
                            </p>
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
                        <button type="button" className="secondary" onClick={clearSelection}>
                          Cancel
                        </button>
                        <button
                          type="button"
                          className="primary"
                          disabled={!canSubmit}
                          onClick={submitPlay}
                        >
                          Play {cardName(activeCard)}
                        </button>
                      </div>
                    </>
                  ) : (
                    <p className="small">
                      You can read your cards now. You can play when it is your turn.
                    </p>
                  )}
                </div>
              ) : myTurn ? (
                <p className="small hand-hint">Tap a card to lift it, read its rule and play it.</p>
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

      {isResult ? (
        <ResultOverlay
          eyebrow={view.phase === 'MATCH_OVER' ? 'Match over' : `Round ${view.roundNumber} over`}
          title={resultTitle}
        >
          {roundWinners.length > 0 ? (
            <p className="result-line">
              {roundWinners.join(' and ')} {roundWinners.length > 1 ? 'each gain' : 'gains'} 1 token.
            </p>
          ) : null}
          <p className="small">
            {view.roundEndReason === 'DECK_EMPTY'
              ? 'The deck ran out. Highest card in hand wins. Ties use the highest total of discarded cards.'
              : 'Only one player was left in the round.'}
          </p>
          {view.revealedHands.length > 0 ? (
            <div className="result-hands">
              {view.revealedHands.map((card, index) => (
                <div
                  className="result-hand reveal-item"
                  key={card.seatId}
                  style={{ animationDelay: `${index * 90}ms` }}
                >
                  <div className="result-hand-card">
                    <CardFace value={card.cardValue} name={cardName(card.cardValue)} />
                  </div>
                  <span className="result-hand-name">{nameOf(card.seatId)}</span>
                </div>
              ))}
            </div>
          ) : null}
          {youAreHost && onNextRound && onNewMatch ? (
            <div className="row row-wrap result-actions">
              {view.phase === 'ROUND_OVER' ? (
                <button type="button" className="primary grow-btn" onClick={onNextRound}>
                  Next round
                </button>
              ) : null}
              <button
                type="button"
                className={view.phase === 'ROUND_OVER' ? 'secondary grow-btn' : 'primary grow-btn'}
                onClick={onNewMatch}
              >
                New match
              </button>
            </div>
          ) : (
            <p className="small">
              {view.phase === 'ROUND_OVER'
                ? 'Waiting for the host to start the next round.'
                : 'Waiting for the host to start a new match.'}
            </p>
          )}
        </ResultOverlay>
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
