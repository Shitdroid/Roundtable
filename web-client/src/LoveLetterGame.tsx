import { useEffect, useState } from 'react'
import type { LlLastPlayView, LoveLetterView, PlayerView } from './protocol'

interface Props {
  view: LoveLetterView
  seatId: string | null
  players: PlayerView[]
  onPlay: (cardValue: number, targetSeatId?: string, guess?: number) => void
}

export const CARD_NAMES: Record<number, string> = {
  1: 'Guard',
  2: 'Priest',
  3: 'Baron',
  4: 'Handmaid',
  5: 'Prince',
  6: 'King',
  7: 'Countess',
  8: 'Princess',
}

export const CARD_TEXT: Record<number, string> = {
  1: 'Guess another player’s card, from 2 to 8. If you are right, they are out.',
  2: 'Privately look at another player’s hand. Your note stays until the round ends.',
  3: 'Compare hands with another player. The lower card is out.',
  4: 'You are protected from other players’ cards until your next turn.',
  5: 'Choose a player. They discard their hand and draw a new card. If it was the Princess, they are out.',
  6: 'Trade hands with another player.',
  7: 'No effect. You must play the Countess if you also hold the King or Prince.',
  8: 'If you play or discard the Princess, you are out.',
}

function cardName(value: number | null | undefined): string {
  if (value == null) return 'Card'
  return CARD_NAMES[value] ?? `Card ${value}`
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

  const nameOf = (id: string | null | undefined): string => {
    if (!id) return 'Player'
    return view.seatNames?.[id] ?? players.find((player) => player.seatId === id)?.name ?? 'Player'
  }

  const inRound = !!seatId && view.activeSeatIds.includes(seatId)
  const eliminated = !!seatId && view.eliminatedSeatIds.includes(seatId)
  const myTurn = view.phase === 'PLAYING' && view.turnSeatId === seatId && !eliminated
  const forcedCountess = view.hand.includes(7) && (view.hand.includes(5) || view.hand.includes(6))
  const activeCard =
    selectedCard != null && view.hand.includes(selectedCard) && (!forcedCountess || selectedCard === 7)
      ? selectedCard
      : null

  const needsOpponent =
    activeCard === 1 || activeCard === 2 || activeCard === 3 || activeCard === 6
  const needsTarget = needsOpponent || activeCard === 5
  const needsGuess = activeCard === 1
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
    if (forcedCountess && value !== 7) return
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

          {view.lastPlay ? <p className="last-play">{describeLastPlay(view.lastPlay, nameOf)}</p> : null}

          {inRound && !eliminated && view.hand.length > 0 ? (
            <div className="hand">
              {!myTurn ? <p className="field">Your card</p> : null}
              <div className="hand-cards">
                {view.hand.map((value, index) => {
                  const disabled = !myTurn || (forcedCountess && value !== 7)
                  const selected = activeCard === value
                  return (
                    <button
                      key={`${value}-${index}`}
                      type="button"
                      className={selected ? 'card-btn selected' : !myTurn ? 'card-btn held' : 'card-btn'}
                      onClick={() => chooseCard(value)}
                      disabled={disabled}
                    >
                      <span className="card-value">{value}</span>
                      <span className="card-name">{cardName(value)}</span>
                    </button>
                  )
                })}
              </div>
              {myTurn && forcedCountess ? (
                <p className="small">You hold the Countess with the King or Prince. You must play the Countess.</p>
              ) : null}

              {myTurn && activeCard != null ? (
                <div className="play-panel">
                  <p className="small">{CARD_TEXT[activeCard]}</p>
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
          {view.lastPlay ? <p className="last-play">{describeLastPlay(view.lastPlay, nameOf)}</p> : null}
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

function describeLastPlay(play: LlLastPlayView, nameOf: (id: string | null | undefined) => string): string {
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
