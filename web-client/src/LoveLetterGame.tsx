import { useEffect, useRef, useState } from 'react'
import type { LlCardInfo, LlLastPlayView, LoveLetterView, PlayerView } from './protocol'
import { CARD_TAGS, CardBack, CardFace } from './LoveLetterCards'
import { Avatar, Pips, ResultSheet, Sheet, TimerRing, Opps } from './TableShell'
import WhatNow from './WhatNow'

// The server's Love Letter turn is 60 seconds (RoomHub.DEFAULT_TURN_MILLIS).
// The view sends only the seconds left, so the ring uses this fixed total.
const LL_TURN_SECONDS = 60
const GUESS_FALLBACK = [2, 3, 4, 5, 6, 7, 8]

interface Props {
  view: LoveLetterView
  seatId: string | null
  players: PlayerView[]
  onPlay: (cardValue: number, targetSeatId?: string, guess?: number) => void
  youAreHost?: boolean
  onHowToPlay?: () => void
  onOpenScores?: () => void
  onNextRound?: () => void
  onNewMatch?: () => void
}

function cardInfo(catalog: LlCardInfo[], value: number | null | undefined): LlCardInfo | undefined {
  if (value == null) return undefined
  return catalog.find((card) => card.value === value)
}

const ShieldIcon = (
  <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d="M12 2 4 5v6c0 5 3.4 8.8 8 11 4.6-2.2 8-6 8-11V5z" />
  </svg>
)

export default function LoveLetterGame({
  view,
  seatId,
  players,
  onPlay,
  youAreHost = false,
  onHowToPlay,
  onOpenScores,
  onNextRound,
  onNewMatch,
}: Props) {
  const [selectedCard, setSelectedCard] = useState<number | null>(null)
  const [target, setTarget] = useState<string | null>(null)
  const [guess, setGuess] = useState<number | null>(null)
  const [secondsLeft, setSecondsLeft] = useState<number | null>(view.turnSecondsLeft ?? null)
  const [tableSheet, setTableSheet] = useState(false)
  const [splashRound, setSplashRound] = useState<number | null>(null)
  const splashedRef = useRef<number | null>(null)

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

  // "Round N" splash when a fresh round begins (nothing played yet). Not on a mid-round reload.
  useEffect(() => {
    if (view.phase !== 'PLAYING' || view.lastPlay || view.discardPile.length > 0) return
    if (splashedRef.current === view.roundNumber) return
    splashedRef.current = view.roundNumber
    setSplashRound(view.roundNumber)
  }, [view.phase, view.roundNumber, view.lastPlay, view.discardPile.length])
  useEffect(() => {
    if (splashRound == null) return
    const timer = window.setTimeout(() => setSplashRound(null), 1900)
    return () => window.clearTimeout(timer)
  }, [splashRound])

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
  const canSubmit = myTurn && activeCard != null && targetOk && guessOk
  // Tapping an avatar picks the target, but only while a card that needs one is lifted on my turn.
  const picking = myTurn && activeCard != null && needsTarget && !noTargetAvailable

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
    if (typeof navigator.vibrate === 'function') navigator.vibrate(8)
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

  if (view.phase === 'LOBBY') {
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
        <WhatNow phase="Lobby" line="Waiting for the host to start a match." />
        <p className="small">2 to 4 players take part. Extra guests watch.</p>
      </section>
    )
  }

  const isPlaying = view.phase === 'PLAYING'
  const isResult = view.phase === 'ROUND_OVER' || view.phase === 'MATCH_OVER'
  const others = view.activeSeatIds.filter((id) => id !== seatId)
  const tokensOf = (id: string) => view.tokens[id] ?? 0
  const guessValues = (catalog.length > 0 ? catalog.map((card) => card.value) : GUESS_FALLBACK).filter(
    (value) => value !== 1,
  )

  // Status line under the table: one sentence on what is happening, one on what to do.
  let statusMain: string
  let statusSub: string
  if (!inRound) {
    statusMain = isPlaying ? `Watching ${nameOf(view.turnSeatId)} play` : 'Watching this match'
    statusSub = 'You can join when the host starts a new match.'
  } else if (eliminated) {
    statusMain = 'You are out this round'
    statusSub = 'Watch the rest of the round play out.'
  } else if (!isPlaying) {
    statusMain = view.phase === 'MATCH_OVER' ? 'Match over' : `Round ${view.roundNumber} over`
    statusSub = 'Waiting for the host.'
  } else if (activeCard != null) {
    statusMain = `${cardName(activeCard)} · ${CARD_TAGS[activeCard]?.toLowerCase() ?? ''}`
    statusSub = myTurn ? cardText(activeCard) : `${cardText(activeCard)} You can play it on your turn.`
  } else if (myTurn) {
    statusMain = 'Your turn'
    statusSub =
      secondsLeft != null && secondsLeft <= 10
        ? 'Time is almost up. At 0 a random legal move is played.'
        : forcedCard
          ? `You must play the ${forcedCard.name} while you hold the ${forcedCard.forcedByHold.map(cardName).join(' or ')}.`
          : 'Tap a card to read it.'
  } else {
    statusMain = `${nameOf(view.turnSeatId)} is thinking…`
    statusSub = 'You can still read your cards.'
  }

  let actionLabel = 'Pick a card'
  if (!myTurn) actionLabel = `Waiting for ${nameOf(view.turnSeatId)}`
  else if (activeCard != null) {
    if (noTargetAvailable) actionLabel = `Play ${cardName(activeCard)} (no effect)`
    else if (needsTarget && !targetOk) actionLabel = 'Choose a player'
    else if (needsGuess && !guessOk) actionLabel = 'Name a card'
    else actionLabel = `Play ${cardName(activeCard)}`
  }

  const selfPickable = picking && seatId != null && validTargets.includes(seatId)
  const showTray = picking && needsGuess && target != null

  // Hand keys keep a card mounted when its neighbour is played, so only a new card animates in.
  const seen = new Map<number, number>()
  const handItems = view.hand.map((value) => {
    const nth = seen.get(value) ?? 0
    seen.set(value, nth + 1)
    return { value, key: `${value}#${nth}` }
  })

  const roundWinners = view.roundWinnerSeatIds
  const matchWinner = view.phase === 'MATCH_OVER' ? view.matchWinnerSeatId : null
  const headline = matchWinner
    ? `${nameOf(matchWinner)} wins the match!`
    : roundWinners.length > 1
      ? `${roundWinners.map(nameOf).join(' and ')} win the round`
      : roundWinners.length === 1
        ? roundWinners[0] === seatId
          ? 'You won the round!'
          : `${nameOf(roundWinners[0])} won the round`
        : `Round ${view.roundNumber} over`
  const shownWinners = matchWinner ? [matchWinner] : roundWinners

  return (
    <div className="tb-game">
      <Opps count={others.length}>
        {others.map((id) => {
          const isTurn = isPlaying && view.turnSeatId === id
          const isOut = view.eliminatedSeatIds.includes(id)
          const isProtected = view.protectedSeatIds.includes(id)
          const targetable = picking && validTargets.includes(id)
          const targeted = picking && target === id
          const cls = ['tb-opp', isTurn ? 'turn' : '', isOut ? 'out' : '', targetable ? 'targetable' : '', targeted ? 'targeted' : '']
            .filter(Boolean)
            .join(' ')
          const states = [isOut ? 'out' : '', isProtected ? 'protected' : '', isTurn ? 'their turn' : '']
            .filter(Boolean)
            .join(', ')
          return (
            <button
              key={id}
              type="button"
              className={cls}
              aria-label={`${nameOf(id)}${states ? `, ${states}` : ''}${targetable ? ', tap to choose' : ''}`}
              onClick={() => {
                if (targetable) {
                  setTarget(id)
                  setGuess(null)
                } else onOpenScores?.()
              }}
            >
              <span className="tb-avatar-wrap">
                {isTurn ? <TimerRing left={secondsLeft} total={LL_TURN_SECONDS} /> : null}
                <Avatar id={id} name={nameOf(id)} />
                {isProtected ? <span className="tb-badge">{ShieldIcon}</span> : null}
              </span>
              <span className="tb-opp-name">{nameOf(id)}</span>
              <Pips count={tokensOf(id)} max={view.tokenTarget} />
            </button>
          )
        })}
      </Opps>

      <section className="tb-mat" aria-label="Table">
        <button
          type="button"
          className="tb-pile"
          aria-label="Deck and discards"
          onClick={() => setTableSheet(true)}
        >
          <CardBack />
          <CardBack />
          <CardBack />
        </button>
        {view.peeks.length > 0 ? (
          <div className="tb-note">
            <small>Only you see</small>
            {view.peeks.map((peek) => (
              <span key={peek.targetSeatId}>
                {nameOf(peek.targetSeatId)}: <b>{cardName(peek.cardValue)}</b>
              </span>
            ))}
          </div>
        ) : null}
        {view.lastPlay ? (
          <>
            <div className="tb-played" key={playKey}>
              <CardFace value={view.lastPlay.cardValue} name={cardName(view.lastPlay.cardValue)} />
            </div>
            <p className="tb-result-line" aria-live="polite" key={`r${playKey}`}>
              {describeLastPlay(view.lastPlay, nameOf, cardName)}
            </p>
          </>
        ) : (
          <>
            <div className="tb-slot">Played cards land here</div>
            <p className="tb-result-line" />
          </>
        )}
        {showTray ? (
          <div className="tb-tray">
            <p>Name a card</p>
            {guessValues.map((value) => (
              <button
                key={value}
                type="button"
                className={guess === value ? 'tb-chip sel' : 'tb-chip'}
                aria-pressed={guess === value}
                onClick={() => setGuess(value)}
              >
                {cardName(value)}
              </button>
            ))}
          </div>
        ) : null}
      </section>

      <section className="tb-dock">
        <div className="tb-status" aria-live="polite">
          {inRound && seatId ? (
            <button
              type="button"
              className={selfPickable ? `tb-avatar-wrap me targetable${target === seatId ? ' targeted' : ''}` : 'tb-avatar-wrap me'}
              disabled={!selfPickable}
              aria-label={selfPickable ? 'Choose yourself' : nameOf(seatId)}
              onClick={() => {
                setTarget(seatId)
                setGuess(null)
              }}
            >
              {myTurn ? <TimerRing left={secondsLeft} total={LL_TURN_SECONDS} /> : null}
              <Avatar id={seatId} name={nameOf(seatId)} />
            </button>
          ) : null}
          <span className="tb-status-text">
            {statusMain}
            <small>{statusSub}</small>
          </span>
          {inRound && seatId ? <Pips count={tokensOf(seatId)} max={view.tokenTarget} /> : null}
        </div>

        <div className="tb-hand" role="group" aria-label="Your hand">
          {inRound && !eliminated && isPlaying
            ? handItems.map(({ value, key }) => {
                const locked = myTurn && forcedValue != null && value !== forcedValue
                const selected = activeCard === value
                const dim = activeCard != null && !selected
                return (
                  <button
                    key={key}
                    type="button"
                    className={`tb-hand-card${selected ? ' sel' : ''}${dim ? ' dim' : ''}${locked ? ' locked' : ''}`}
                    onClick={() => chooseCard(value)}
                    disabled={locked}
                    aria-pressed={selected}
                    aria-label={`${cardName(value)}, value ${value}`}
                  >
                    <CardFace value={value} name={cardName(value)} />
                  </button>
                )
              })
            : null}
        </div>

        {inRound && !eliminated && isPlaying ? (
          <button type="button" className="tb-primary" disabled={!canSubmit} onClick={submitPlay}>
            {actionLabel}
          </button>
        ) : null}
      </section>

      {splashRound != null ? (
        <div className="tb-splash" aria-hidden="true">
          <b>Round {splashRound}</b>
        </div>
      ) : null}

      {tableSheet ? (
        <Sheet title="Deck and discards" onClose={() => setTableSheet(false)}>
          <ul className="tb-list">
            <li>
              <span>Deck</span>
              <b>{view.deckCount} cards left</b>
            </li>
            {view.setAsideCards.length > 0 ? (
              <li>
                <span>Set aside face up</span>
                <b>{view.setAsideCards.map((value) => cardName(value)).join(', ')}</b>
              </li>
            ) : null}
          </ul>
          <h3 className="tb-sheet-sub">Discards so far</h3>
          {view.discardPile.length === 0 ? (
            <p className="tb-muted">Nothing has been played yet.</p>
          ) : (
            <ul className="tb-list">
              {view.discardPile.map((card, index) => (
                <li key={`${card.seatId}-${index}`}>
                  <span>{nameOf(card.seatId)}</span>
                  <b>{cardName(card.cardValue)}</b>
                </li>
              ))}
            </ul>
          )}
        </Sheet>
      ) : null}

      {isResult ? (
        <ResultSheet
          eyebrow={view.phase === 'MATCH_OVER' ? 'Match over' : `Round ${view.roundNumber} over`}
          title={headline}
        >
          {shownWinners.length > 0 ? (
            <div className="tb-winners">
              {shownWinners.map((id) => (
                <span key={id} className="tb-winner">
                  <Avatar id={id} name={nameOf(id)} className="big" />
                  <span>{nameOf(id)}</span>
                </span>
              ))}
            </div>
          ) : null}
          <p className="tb-muted">
            {view.roundEndReason === 'DECK_EMPTY'
              ? 'The deck ran out. Highest card in hand wins. Ties use the highest total of discarded cards.'
              : 'Only one player was left in the round.'}
          </p>
          {view.revealedHands.length > 0 ? (
            <div className="tb-reveals">
              {view.revealedHands.map((card, index) => (
                <div key={card.seatId} className="tb-reveal" style={{ animationDelay: `${index * 90}ms` }}>
                  <div className="tb-reveal-card">
                    <CardFace value={card.cardValue} name={cardName(card.cardValue)} />
                  </div>
                  <span>{nameOf(card.seatId)}</span>
                </div>
              ))}
            </div>
          ) : null}
          <ul className="tb-standings">
            {view.activeSeatIds.map((id) => {
              const won = roundWinners.includes(id)
              return (
                <li key={id}>
                  <Avatar id={id} name={nameOf(id)} />
                  <span className="grow">
                    {nameOf(id)}
                    {id === seatId ? ' (you)' : ''}
                  </span>
                  <Pips count={tokensOf(id)} max={view.tokenTarget} newIndex={won ? tokensOf(id) - 1 : -1} />
                </li>
              )
            })}
          </ul>
          {youAreHost && onNextRound && onNewMatch ? (
            <div className="tb-result-actions">
              {view.phase === 'ROUND_OVER' ? (
                <button type="button" className="tb-primary" onClick={onNextRound}>
                  Next round
                </button>
              ) : null}
              <button
                type="button"
                className={view.phase === 'ROUND_OVER' ? 'tb-ghost' : 'tb-primary'}
                onClick={onNewMatch}
              >
                New match
              </button>
            </div>
          ) : (
            <p className="tb-muted">
              {view.phase === 'ROUND_OVER'
                ? 'Waiting for the host to start the next round.'
                : 'Waiting for the host to start a new match.'}
            </p>
          )}
        </ResultSheet>
      ) : null}
    </div>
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
      // Only the two players involved receive the cards; everyone else sees the outcome.
      const cards =
        mine !== undefined && theirs !== undefined
          ? ` ${actor}: ${cardName(mine)}, ${target}: ${cardName(theirs)}.`
          : ''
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
