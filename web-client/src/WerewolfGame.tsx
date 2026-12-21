import { useEffect, useState } from 'react'
import { WW_VOTE_SKIP, type PlayerView, type WerewolfView, type WwNoteView, type WwRoleInfo, type WwTimelineEvent } from './protocol'
import { Icon } from './Icons'
import { Avatar, ResultSheet, Opps, Sheet } from './TableShell'
import NightReplay from './NightReplay'
import { RoleFace } from './WerewolfCards'

interface Props {
  view: WerewolfView
  seatId: string | null
  players: PlayerView[]
  onAction: (targets: string[]) => void
  onVote: (targetSeatId: string | null) => void
  /** Done reading a night result. The host may pass seats to move on for. */
  onContinue: (forSeatIds?: string[]) => void
  youAreHost?: boolean
  onStartVote?: () => void
  onFinishVote?: () => void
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

const MoonScene = (
  <svg className="tb-scene-icon" viewBox="0 0 64 64" aria-hidden="true">
    <path d="M44 8 A24 24 0 1 0 56 44 A19 19 0 0 1 44 8 Z" fill="#f2e4b1" />
    <circle cx="50" cy="14" r="1.8" fill="#f2e4b1" />
    <circle cx="56" cy="26" r="1.2" fill="#f2e4b1" />
    <circle cx="36" cy="10" r="1.2" fill="#f2e4b1" />
  </svg>
)

const SunScene = (
  <svg className="tb-scene-icon" viewBox="0 0 64 64" aria-hidden="true" fill="none" stroke="#f2c866" strokeWidth="3.5" strokeLinecap="round">
    <circle cx="32" cy="32" r="11" fill="#f2c866" />
    <path d="M32 8 V14 M32 50 V56 M8 32 H14 M50 32 H56 M15 15 L19 19 M45 45 L49 49 M49 15 L45 19 M19 45 L15 49" />
  </svg>
)

const CheckIcon = (
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M5 12.5 L10 17.5 L19 7" />
  </svg>
)

export default function WerewolfGame({
  view,
  seatId,
  players,
  onAction,
  onVote,
  onContinue,
  youAreHost = false,
  onStartVote,
  onFinishVote,
  onNewMatch,
}: Props) {
  const [picked, setPicked] = useState<string[]>([])
  const [modeKind, setModeKind] = useState<string | null>(null)
  const [secretsOpen, setSecretsOpen] = useState(false)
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
  const sideOf = (role: string): string => catalog.find((item) => item.id === role)?.side ?? 'VILLAGE'
  // Players have no label from the server, so fall back to their name. Center cards carry a label.
  const targetName = (id: string): string => {
    const fromMode = activeMode?.targets.find((target) => target.id === id)?.label
    return fromMode || nameOf(id)
  }
  const isCenter = (id: string) => id.startsWith('center:')

  const inMatch = !!seatId && view.activeSeatIds.includes(seatId)
  const others = view.activeSeatIds.filter((id) => id !== seatId)
  const role = view.role ?? null
  const votedCount = view.votedSeatIds.length
  const myVote = view.myVoteTargetId ?? null
  const skippedVote = myVote === WW_VOTE_SKIP
  const voting = view.phase === 'VOTE' && inMatch

  const review = view.review ?? []
  const reviewing = inMatch && view.phase === 'NIGHT' && review.length > 0
  const waitingOn = view.waitingOn ?? []

  function describeNote(note: WwNoteView): string {
    const roleName = wwRoleName(catalog, note.role)
    switch (note.kind) {
      case 'LONE_WEREWOLF':
        return 'You are the only Werewolf.'
      case 'TEAMMATE':
        return `${nameOf(note.seatId)} is also a Werewolf.`
      case 'SAW_ROLE':
        return `You looked at ${note.label ?? (note.seatId ? `${nameOf(note.seatId)}’s card` : 'a card')}: ${roleName}.`
      case 'YOUR_CARD':
        return `At the end of the night your card was ${roleName}.`
      case 'ROBBED':
        return `You swapped with ${nameOf(note.seatId)}. Your new card is ${roleName}.`
      case 'SWAPPED_TWO':
        return `You swapped the cards of ${nameOf(note.seatId)} and ${nameOf(note.otherSeatId)}. You did not look at them.`
      case 'SWAPPED_CENTER':
        return `You swapped with the ${(note.label ?? 'center card').toLowerCase()}. You did not look at it.`
      default:
        return ''
    }
  }
  const noteLines = view.notes.map(describeNote).filter(Boolean)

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

  // Status line under the table.
  let statusMain = 'Waiting'
  let statusSub = ''
  if (!inMatch) {
    statusMain = 'Watching this match'
    statusSub = 'You can join when the host starts a new match.'
  } else if (view.phase === 'NIGHT') {
    statusMain = reviewing ? 'Your result' : action ? 'Your turn' : 'Night'
    statusSub = reviewing
      ? 'Take your time. The night waits until you tap Got it.'
      : action
        ? 'Follow the prompt on the table.'
        : 'Keep quiet. The night moves on by itself.'
  } else if (view.phase === 'DISCUSSION') {
    statusMain = 'Day'
    statusSub = youAreHost
      ? 'Talk it over, then start the vote when everyone is ready.'
      : 'Talk with the table. The host starts the vote.'
  } else if (view.phase === 'VOTE') {
    statusMain = myVote
      ? skippedVote
        ? 'You voted to skip'
        : `You voted for ${nameOf(myVote)}`
      : 'Cast your vote'
    statusSub = `${votedCount} of ${view.activeSeatIds.length} voted. You can change your vote until it is revealed.`
  } else if (view.phase === 'REVEALED') {
    statusMain = 'Match revealed'
    statusSub = 'Waiting for the host.'
  }

  function describeEvent(event: WwTimelineEvent): string {
    const who = nameOf(event.seatId)
    const roleLabel = wwRoleName(catalog, event.role)
    const aim = (id: string, label: string) => (id.startsWith('center:') ? `the ${label.toLowerCase()}` : `${nameOf(id)}’s card`)
    const seen = event.seen.map((item) => wwRoleName(catalog, item))
    switch (event.kind) {
      case 'DEALT':
        return 'The cards are dealt. Everyone starts with the card they saw.'
      case 'WEREWOLVES': {
        const names = event.targets.map((target) => nameOf(target.id))
        return names.length === 1
          ? `${names[0]} woke up as the only Werewolf.`
          : `The Werewolves woke up and saw each other: ${names.join(', ')}.`
      }
      case 'LOOKED':
        return `${who} (${roleLabel}) looked at ${event.targets
          .map((target, index) => `${aim(target.id, target.label)}: ${seen[index] ?? '?'}`)
          .join(', ')}.`
      case 'ROBBED':
        return `${who} (${roleLabel}) swapped cards with ${nameOf(event.targets[0]?.id)} and became ${seen[0] ?? '?'}.`
      case 'SWAPPED_TWO':
        return `${who} (${roleLabel}) swapped the cards of ${nameOf(event.targets[0]?.id)} and ${nameOf(event.targets[1]?.id)}.`
      case 'SWAPPED_CENTER':
        return `${who} (${roleLabel}) swapped with the ${(event.targets[0]?.label ?? 'center card').toLowerCase()}.`
      case 'INSOMNIAC':
        return `${who} (${roleLabel}) woke at the end of the night and saw ${seen[0] ?? '?'}.`
      case 'SKIPPED':
        return `${who} (${roleLabel}) chose to do nothing.`
      default:
        return ''
    }
  }

  const showRole = inMatch && role != null && view.phase === 'NIGHT' && !reviewing
  const nightPrompt = view.phase === 'NIGHT' && inMatch && action && activeMode
  const winners = view.winnerSeatIds

  return (
    <div className="tb-game">
      <Opps count={others.length}>
        {others.map((id) => {
          const voted = view.phase === 'VOTE' && view.votedSeatIds.includes(id)
          const targeted = voting && myVote === id
          const cls = ['tb-opp', voting ? 'targetable' : '', targeted ? 'targeted' : ''].filter(Boolean).join(' ')
          return (
            <button
              key={id}
              type="button"
              className={cls}
              disabled={!voting}
              aria-pressed={voting ? targeted : undefined}
              aria-label={`${nameOf(id)}${voted ? ', has voted' : ''}${voting ? ', tap to vote' : ''}`}
              onClick={() => onVote(id)}
            >
              <span className="tb-avatar-wrap">
                <Avatar id={id} name={nameOf(id)} />
                {voted ? <span className="tb-badge ok">{CheckIcon}</span> : null}
              </span>
              <span className="tb-opp-name">{nameOf(id)}</span>
            </button>
          )
        })}
      </Opps>

      <section className={`tb-mat${nightPrompt || reviewing ? ' scroll' : ''}`} aria-label="Table">
        {reviewing ? (
          <div className="tb-prompt tb-review" aria-live="polite">
            <h3>What you learned</h3>
            {review.map((note, index) => (
              <div key={index} className="tb-review-item">
                {note.role && (note.kind === 'SAW_ROLE' || note.kind === 'ROBBED') ? (
                  <div className="tb-review-card">
                    <RoleFace role={note.role} name={wwRoleName(catalog, note.role)} side={sideOf(note.role)} />
                  </div>
                ) : null}
                <p>{describeNote(note)}</p>
              </div>
            ))}
          </div>
        ) : nightPrompt && action && activeMode ? (
          <div className="tb-prompt">
            {modes.length > 1 ? (
              <div className="tb-choices" role="group" aria-label="Choose what to look at">
                {modes.map((mode) => (
                  <button
                    key={mode.kind}
                    type="button"
                    className={mode.kind === activeMode.kind ? 'tb-chip sel' : 'tb-chip'}
                    aria-pressed={mode.kind === activeMode.kind}
                    onClick={() => {
                      setModeKind(mode.kind)
                      setPicked([])
                    }}
                  >
                    {mode.label}
                  </button>
                ))}
              </div>
            ) : null}
            <h3>{activeMode.prompt}</h3>
            {activeMode.hint ? <p>{activeMode.hint}</p> : null}
            <div className="tb-choices">
              {activeMode.targets.map((target) => (
                <button
                  key={target.id}
                  type="button"
                  className={`${picked.includes(target.id) ? 'tb-chip sel' : 'tb-chip'}${isCenter(target.id) ? '' : ' who'}`}
                  aria-pressed={picked.includes(target.id)}
                  onClick={() => pickTarget(target.id)}
                >
                  {isCenter(target.id) ? null : <Avatar id={target.id} name={nameOf(target.id)} className="sm" />}
                  {targetName(target.id)}
                </button>
              ))}
            </div>
          </div>
        ) : view.phase === 'NIGHT' ? (
          <div className="tb-scene" aria-live="polite">
            {MoonScene}
            <h3>Night has fallen.</h3>
            <p>
              {inMatch
                ? 'Pretend to be busy or scroll your phone. Do not show your screen to others.'
                : 'The players are taking their night turns. Stay quiet.'}
            </p>
          </div>
        ) : view.phase === 'VOTE' ? (
          <div className="tb-scene">
            <h3>Who is a Werewolf?</h3>
            <p>
              {voting
                ? 'Tap a player above to vote. A skip vote means no one is voted out.'
                : 'The players are voting.'}
            </p>
            {voting ? (
              <button
                type="button"
                className={skippedVote ? 'tb-chip sel' : 'tb-chip'}
                aria-pressed={skippedVote}
                onClick={() => onVote(null)}
              >
                Skip vote
              </button>
            ) : null}
          </div>
        ) : (
          <div className="tb-scene">
            {SunScene}
            <h3>The day begins.</h3>
            <p>{inMatch ? 'Talk it over. Who is hiding something?' : 'The players are talking.'}</p>
          </div>
        )}
        {inMatch && (view.phase === 'DISCUSSION' || view.phase === 'VOTE') && noteLines.length > 0 ? (
          <button type="button" className="tb-secret-btn" onClick={() => setSecretsOpen(true)}>
            <Icon name="reveal" size={18} />
            My secrets
          </button>
        ) : null}
      </section>

      <section className="tb-dock">
        <div className="tb-status" aria-live="polite">
          {inMatch && seatId ? (
            <span className="tb-avatar-wrap me">
              <Avatar id={seatId} name={nameOf(seatId)} />
            </span>
          ) : null}
          <span className="tb-status-text">
            {statusMain}
            <small>{statusSub}</small>
          </span>
        </div>

        {showRole && role ? (
          <div className="tb-role">
            <div className="tb-role-card">
              <RoleFace role={role} name={wwRoleName(catalog, role)} side={sideOf(role)} />
            </div>
            <p>{wwRoleText(catalog, role)}</p>
          </div>
        ) : null}

        {reviewing ? (
          <button type="button" className="tb-primary" onClick={() => onContinue()}>
            Got it
          </button>
        ) : null}
        {youAreHost && view.phase === 'NIGHT' && waitingOn.length > 0 && !reviewing ? (
          <p className="tb-hint">
            {waitingOn.map(nameOf).join(', ')} {waitingOn.length > 1 ? 'are' : 'is'} reading a result.{' '}
            <button type="button" className="tb-link inline" onClick={() => onContinue(waitingOn)}>
              Skip waiting
            </button>
          </p>
        ) : null}

        {nightPrompt && action && activeMode ? (
          <div className="tb-actions">
            {action.allowSkip ? (
              <button
                type="button"
                className="tb-link"
                onClick={() => {
                  setPicked([])
                  onAction([])
                }}
              >
                {action.skipLabel || 'Skip'}
              </button>
            ) : picked.length > 0 ? (
              <button type="button" className="tb-link" onClick={() => setPicked([])}>
                Clear
              </button>
            ) : null}
            <button
              type="button"
              className="tb-primary"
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
        ) : null}

        {youAreHost && view.phase === 'DISCUSSION' && onStartVote ? (
          <button type="button" className="tb-primary" onClick={onStartVote}>
            Start the vote
          </button>
        ) : null}
        {youAreHost && view.phase === 'VOTE' && onFinishVote ? (
          <button type="button" className="tb-primary" onClick={onFinishVote}>
            Reveal the vote
          </button>
        ) : null}
      </section>

      {secretsOpen ? (
        <Sheet title="What you know" onClose={() => setSecretsOpen(false)}>
          <ul className="tb-secret-list">
            {noteLines.map((line, index) => (
              <li key={index}>{line}</li>
            ))}
          </ul>
          <p className="tb-muted">Only you can see this.</p>
        </Sheet>
      ) : null}

      {view.phase === 'REVEALED' ? (
        <ResultSheet eyebrow="Match revealed" title={view.outcomeTitle ?? 'Match revealed.'}>
          <p className="tb-muted">
            {view.eliminatedSeatId ? `${nameOf(view.eliminatedSeatId)} was voted out.` : 'No one was voted out.'}{' '}
            {view.outcomeDetail}
          </p>
          {winners.length > 0 ? (
            <div className="tb-winners">
              {winners.map((id) => (
                <span key={id} className="tb-winner">
                  <Avatar id={id} name={nameOf(id)} className={winners.length > 8 ? '' : 'big'} />
                  <span>{nameOf(id)}</span>
                </span>
              ))}
            </div>
          ) : (
            <p className="tb-muted">No player scores this match.</p>
          )}
          <div className={`tb-reveals${view.finalRoles.length > 12 ? ' tiny' : view.finalRoles.length > 6 ? ' small' : ''}`}>
            {view.finalRoles.map((card, index) => (
              <div key={card.seatId} className="tb-reveal" style={{ animationDelay: `${index * 70}ms` }}>
                <div className="tb-reveal-card">
                  <RoleFace role={card.role} name={wwRoleName(catalog, card.role)} side={sideOf(card.role)} />
                </div>
                <span>
                  {nameOf(card.seatId)}
                  {card.seatId === seatId ? ' (you)' : ''}
                </span>
              </div>
            ))}
          </div>
          {view.finalCenterRoles.length > 0 ? (
            <>
              <p className="tb-eyebrow">Center cards</p>
              <div className="tb-reveals small">
                {view.finalCenterRoles.map((centerRole, index) => (
                  <div key={`${index}-${centerRole}`} className="tb-reveal">
                    <div className="tb-reveal-card">
                      <RoleFace
                        role={centerRole}
                        name={wwRoleName(catalog, centerRole)}
                        side={sideOf(centerRole)}
                      />
                    </div>
                  </div>
                ))}
              </div>
            </>
          ) : null}
          {view.timeline.length > 0 ? (
            <>
              <p className="tb-eyebrow">What happened in the night</p>
              <NightReplay
                events={view.timeline}
                catalog={catalog}
                nameOf={nameOf}
                describe={describeEvent}
              />
            </>
          ) : null}
          <p className="tb-eyebrow">Votes</p>
          <ul className="tb-standings">
            {view.votes.map((vote) => (
              <li key={vote.voterSeatId}>
                <Avatar id={vote.voterSeatId} name={nameOf(vote.voterSeatId)} />
                <span className="grow">
                  {nameOf(vote.voterSeatId)}
                  <span className="tb-vote-arrow">
                    {vote.targetSeatId === WW_VOTE_SKIP
                      ? ' voted to skip'
                      : vote.targetSeatId
                        ? ` → ${nameOf(vote.targetSeatId)}`
                        : ' abstained'}
                  </span>
                </span>
              </li>
            ))}
          </ul>
          {youAreHost && onNewMatch ? (
            <div className="tb-result-actions">
              <button type="button" className="tb-primary" onClick={onNewMatch}>
                New match
              </button>
            </div>
          ) : (
            <p className="tb-muted">Waiting for the host to start a new match.</p>
          )}
        </ResultSheet>
      ) : null}
    </div>
  )
}
