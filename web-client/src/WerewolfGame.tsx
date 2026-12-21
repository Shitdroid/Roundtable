import { useEffect, useState } from 'react'
import { WW_VOTE_SKIP, type PlayerView, type WerewolfView, type WwRoleInfo } from './protocol'
import ResultOverlay from './ResultOverlay'
import WhatNow from './WhatNow'

interface Props {
  view: WerewolfView
  seatId: string | null
  players: PlayerView[]
  onAction: (targets: string[]) => void
  onVote: (targetSeatId: string | null) => void
  youAreHost?: boolean
  onHowToPlay?: () => void
  onNewMatch?: () => void
}

export function wwRoleName(catalog: WwRoleInfo[], role: string | null | undefined): string {
  if (!role) return 'Unknown'
  return catalog.find((item) => item.id === role)?.name ?? role
}

export function wwRoleText(catalog: WwRoleInfo[], role: string | null | undefined): string {
  if (!role) return ''
  return catalog.find((item) => item.id === role)?.text ?? ''
}

export default function WerewolfGame({
  view,
  seatId,
  players,
  onAction,
  onVote,
  youAreHost = false,
  onHowToPlay,
  onNewMatch,
}: Props) {
  const [picked, setPicked] = useState<string[]>([])
  const [modeKind, setModeKind] = useState<string | null>(null)
  const action = view.pendingAction ?? null
  const modes = action?.modes ?? []
  const activeMode = modes.find((mode) => mode.kind === modeKind) ?? modes[0] ?? null
  const actionKey = action
    ? `${view.roundNumber}:${view.nightStep}:${action.modes
        .map((mode) => `${mode.kind}:${mode.targets.map((target) => target.id).join(',')}`)
        .join('|')}`
    : 'none'

  useEffect(() => {
    setPicked([])
    setModeKind(null)
  }, [view.phase, view.roundNumber, actionKey])

  const catalog = view.roleCatalog ?? []
  const nameOf = (id: string | null | undefined): string => {
    if (!id) return 'Player'
    return view.seatNames?.[id] ?? players.find((player) => player.seatId === id)?.name ?? 'Player'
  }
  const targetName = (id: string): string => {
    const fromMode = activeMode?.targets.find((target) => target.id === id)?.label
    if (fromMode) return fromMode
    return nameOf(id)
  }

  const inMatch = !!seatId && view.activeSeatIds.includes(seatId)
  const others = view.activeSeatIds.filter((id) => id !== seatId)
  const role = view.role ?? null
  const votedCount = view.votedSeatIds.length
  const myVote = view.myVoteTargetId ?? null
  const skippedVote = myVote === WW_VOTE_SKIP

  const teammates = view.notes
    .filter((note) => note.kind === 'TEAMMATE' && note.seatId)
    .map((note) => nameOf(note.seatId))
  const factNotes = view.notes.filter((note) => note.kind !== 'TEAMMATE')

  const deckSummary = catalog
    .map((info) => ({ info, count: view.deckRoles.filter((id) => id === info.id).length }))
    .filter((item) => item.count > 0)
    .map((item) => `${item.count} ${item.info.name}`)
    .join(', ')

  function pickTarget(id: string) {
    if (!activeMode) return
    setPicked((previous) => {
      if (previous.includes(id)) return previous.filter((item) => item !== id)
      if (activeMode.choose === 1) return [id]
      if (previous.length >= activeMode.choose) return [...previous.slice(1), id]
      return [...previous, id]
    })
  }

  const canSubmit = !!activeMode && picked.length === activeMode.choose

  // What the player knows in the day and at the vote. The role card itself shows only in the night.
  const privateNotes: string[] = [
    ...(role === 'WEREWOLF'
      ? [teammates.length > 0 ? `Other Werewolves: ${teammates.join(', ')}.` : 'You are the only Werewolf.']
      : []),
    ...factNotes
      .map((note) =>
        note.kind === 'SAW_ROLE'
          ? `You looked at ${note.label ?? (note.seatId ? nameOf(note.seatId) : 'a card')}: ${wwRoleName(
              catalog,
              note.role,
            )}.`
          : note.kind === 'YOUR_CARD'
            ? `Your card is now ${wwRoleName(catalog, note.role)}.`
            : '',
      )
      .filter(Boolean),
  ]

  let whatPhase = 'Lobby'
  let whatLine = 'Waiting for the host to start a match.'
  if (view.phase === 'NIGHT') {
    whatPhase = 'Night'
    if (inMatch && action) whatLine = 'Your turn. Follow the prompt below.'
    else if (inMatch) whatLine = 'Keep quiet. The night moves on by itself.'
    else whatLine = 'Night is in progress. Stay quiet.'
  } else if (view.phase === 'DISCUSSION') {
    whatPhase = 'Day'
    whatLine = inMatch
      ? 'Talk with the table. The host starts the vote when everyone is ready.'
      : 'The players are talking.'
  } else if (view.phase === 'VOTE') {
    whatPhase = 'Vote'
    if (!inMatch) whatLine = 'The players are voting.'
    else if (myVote) {
      whatLine = skippedVote
        ? 'You voted to skip. You can change it.'
        : `You voted for ${nameOf(myVote)}. You can change it.`
    } else {
      whatLine = 'Choose a player to vote for, or vote to skip.'
    }
  } else if (view.phase === 'REVEALED') {
    whatPhase = 'Reveal'
    whatLine = 'Waiting for the host to start a new match.'
  }

  return (
    <section className="game werewolf" aria-label="Werewolf">
      <div className="game-head">
        <h3>Werewolf</h3>
        {onHowToPlay ? (
          <button type="button" className="small-btn" onClick={onHowToPlay}>
            How to play
          </button>
        ) : null}
      </div>
      <WhatNow phase={whatPhase} line={whatLine} />

      {view.phase === 'LOBBY' ? (
        <div className="stack">
          <p className="small">3 to 10 players take part. Extra guests watch.</p>
          {deckSummary ? (
            <p className="small">
              Cards chosen by the host: {deckSummary}.
              {view.centerCount > 0 ? ` ${view.centerCount} of these cards go in the center.` : ''}
            </p>
          ) : null}
        </div>
      ) : null}

      {view.phase !== 'LOBBY' && !inMatch ? (
        <p className="notice">You are watching this match.</p>
      ) : null}

      {inMatch && role && view.phase === 'NIGHT' ? (
        <div className="role-card">
          <p className="eyebrow">Your card</p>
          <p className="role-name">{wwRoleName(catalog, role)}</p>
          <p className="small">{wwRoleText(catalog, role)}</p>
          {role === 'WEREWOLF' ? (
            <p className="small">
              {teammates.length > 0
                ? `Other Werewolves: ${teammates.join(', ')}.`
                : 'You are the only Werewolf.'}
            </p>
          ) : null}
          {factNotes.map((note, index) => (
            <p className="ok" key={`${note.kind}-${note.seatId ?? ''}-${index}`}>
              {note.kind === 'SAW_ROLE'
                ? `You looked at ${note.label ?? (note.seatId ? nameOf(note.seatId) : 'a card')}: ${wwRoleName(
                    catalog,
                    note.role,
                  )}.`
                : null}
              {note.kind === 'YOUR_CARD'
                ? `Your card is now ${wwRoleName(catalog, note.role)}.`
                : null}
            </p>
          ))}
        </div>
      ) : null}

      {view.phase === 'NIGHT' ? (
        <>
          {inMatch && action && activeMode ? (
            <div className="play-panel">
              {modes.length > 1 ? (
                <div className="row row-wrap" role="group" aria-label="Choose what to look at">
                  {modes.map((mode) => {
                    const selected = mode.kind === activeMode.kind
                    return (
                      <button
                        key={mode.kind}
                        type="button"
                        className={selected ? 'choice selected' : 'choice'}
                        aria-pressed={selected}
                        onClick={() => {
                          setModeKind(mode.kind)
                          setPicked([])
                        }}
                      >
                        {mode.label}
                      </button>
                    )
                  })}
                </div>
              ) : null}
              <p className="field">{activeMode.prompt}</p>
              {activeMode.hint ? <p className="small">{activeMode.hint}</p> : null}
              <div className="choices">
                {activeMode.targets.map((target) => {
                  const selected = picked.includes(target.id)
                  return (
                    <button
                      key={target.id}
                      type="button"
                      className={selected ? 'choice selected' : 'choice'}
                      aria-pressed={selected}
                      onClick={() => pickTarget(target.id)}
                    >
                      {targetName(target.id)}
                    </button>
                  )
                })}
              </div>
              <div className="row">
                {action.allowSkip ? (
                  <button
                    type="button"
                    className="secondary grow-btn"
                    onClick={() => {
                      setPicked([])
                      onAction([])
                    }}
                  >
                    {action.skipLabel || 'Skip'}
                  </button>
                ) : picked.length > 0 ? (
                  <button type="button" className="secondary grow-btn" onClick={() => setPicked([])}>
                    Clear
                  </button>
                ) : null}
                <button
                  type="button"
                  className="primary grow-btn"
                  disabled={!canSubmit}
                  onClick={() => {
                    if (!canSubmit) return
                    const targets = picked
                    setPicked([])
                    onAction(targets)
                  }}
                >
                  {activeMode.submitLabel || 'Confirm'}
                </button>
              </div>
            </div>
          ) : inMatch ? (
            <div className="night-card" aria-live="polite">
              <p className="night-title">Night has fallen.</p>
              <p className="night-hint">
                Pretend to be busy or scroll your phone. Do not show your screen to others.
              </p>
            </div>
          ) : (
            <div className="night-card" aria-live="polite">
              <p className="night-title">Night has fallen.</p>
              <p className="night-hint">The players are taking their night turns. Stay quiet.</p>
            </div>
          )}
        </>
      ) : null}

      {inMatch && (view.phase === 'DISCUSSION' || view.phase === 'VOTE') && privateNotes.length > 0 ? (
        <div className="notes">
          <h3>Your private notes</h3>
          <ul className="guide-list">
            {privateNotes.map((line, index) => (
              <li key={index}>{line}</li>
            ))}
          </ul>
        </div>
      ) : null}

      {view.phase === 'VOTE' ? (
        <div className="stack">
          <p className="small" aria-live="polite">
            {votedCount} of {view.activeSeatIds.length} voted. You can change your vote until the vote
            is revealed.
          </p>
          {inMatch ? (
            <div className="choices" role="group" aria-label="Vote for a player or skip">
              {others.map((id) => (
                <button
                  key={id}
                  type="button"
                  className={myVote === id ? 'choice selected' : 'choice'}
                  aria-pressed={myVote === id}
                  onClick={() => onVote(id)}
                >
                  {nameOf(id)}
                </button>
              ))}
              <button
                type="button"
                className={skippedVote ? 'choice selected' : 'choice'}
                aria-pressed={skippedVote}
                onClick={() => onVote(null)}
              >
                Skip vote
              </button>
            </div>
          ) : null}
          <p className="small">
            A skip vote means no one is voted out. If more than half of the players vote to skip, the
            skip wins. When every player has voted, the vote is revealed at once.
          </p>
        </div>
      ) : null}

      {view.phase !== 'LOBBY' ? (
        <ul className="players compact" aria-label="Players in this match">
          {view.activeSeatIds.map((id) => {
            const voted = view.phase === 'VOTE' && view.votedSeatIds.includes(id)
            return (
              <li key={id}>
                <span className="avatar">{nameOf(id).slice(0, 1).toUpperCase()}</span>
                <span className="grow">
                  {nameOf(id)}
                  {id === seatId ? ' (you)' : ''}
                  {voted ? <span className="tags"> · voted</span> : null}
                </span>
              </li>
            )
          })}
        </ul>
      ) : null}

      {view.phase === 'REVEALED' ? (
        <ResultOverlay eyebrow="Match revealed" title={view.outcomeTitle ?? 'Match revealed.'}>
          <p className="result-line">
            {view.eliminatedSeatId
              ? `${nameOf(view.eliminatedSeatId)} was voted out.`
              : 'No one was voted out.'}{' '}
            {view.outcomeDetail}
          </p>
          {view.winnerSeatIds.length > 0 ? (
            <p className="ok">Winners: {view.winnerSeatIds.map(nameOf).join(', ')}</p>
          ) : (
            <p className="small">No player scores this match.</p>
          )}
          <div className="stack">
            <h3>Final cards</h3>
            <ul className="players compact">
              {view.finalRoles.map((card, index) => (
                <li
                  className="reveal-item"
                  key={card.seatId}
                  style={{ animationDelay: `${index * 70}ms` }}
                >
                  <span className="avatar">{nameOf(card.seatId).slice(0, 1).toUpperCase()}</span>
                  <span className="grow">
                    {nameOf(card.seatId)}
                    {card.seatId === seatId ? ' (you)' : ''}
                  </span>
                  <span className="chip">{wwRoleName(catalog, card.role)}</span>
                </li>
              ))}
            </ul>
          </div>
          {view.finalCenterRoles.length > 0 ? (
            <div className="stack">
              <h3>Center cards</h3>
              <div className="row row-wrap">
                {view.finalCenterRoles.map((centerRole, index) => (
                  <span className="chip" key={`${index}-${centerRole}`}>
                    {wwRoleName(catalog, centerRole)}
                  </span>
                ))}
              </div>
            </div>
          ) : null}
          <div className="stack">
            <h3>Votes</h3>
            <ul className="guide-list">
              {view.votes.map((vote) => (
                <li key={vote.voterSeatId}>
                  {nameOf(vote.voterSeatId)}{' '}
                  {vote.targetSeatId === WW_VOTE_SKIP
                    ? 'voted to skip.'
                    : vote.targetSeatId
                      ? `voted for ${nameOf(vote.targetSeatId)}.`
                      : 'did not vote (abstained).'}
                </li>
              ))}
            </ul>
          </div>
          {youAreHost && onNewMatch ? (
            <div className="row row-wrap result-actions">
              <button type="button" className="primary grow-btn" onClick={onNewMatch}>
                New match
              </button>
            </div>
          ) : (
            <p className="small">Waiting for the host to start a new match.</p>
          )}
        </ResultOverlay>
      ) : null}
    </section>
  )
}
