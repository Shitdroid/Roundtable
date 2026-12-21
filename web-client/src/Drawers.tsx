import { useEffect, useRef, useState, type ReactNode, type RefObject } from 'react'
import {
  WW_MAX_CENTER,
  WW_MAX_PLAYERS,
  WW_MIN_PLAYERS,
  LL_MAX_PLAYERS,
  type GameId,
  type GameInfo,
  type LlCardInfo,
  type LoveLetterView,
  type PlayerView,
  type ScoreboardView,
  type WerewolfView,
  type WwRoleInfo,
} from './protocol'
import { wwRoleName } from './WerewolfGame'
import {
  ACCENT_SWATCHES,
  BACKGROUND_SWATCHES,
  THEME_PRESETS,
  hexToRgba,
  inkOn,
  isHexColor,
  rgbaToHex,
  type ThemeState,
  type ThemeSwatch,
} from './theme'

export type DrawerKind = 'players' | 'info' | 'theme' | 'scores' | null
export type InfoTabKind = 'rules' | 'how' | 'room'

const INFO_TABS: { id: InfoTabKind; label: string }[] = [
  { id: 'rules', label: 'Game rules' },
  { id: 'how', label: 'How to play' },
  { id: 'room', label: 'Room systems' },
]

export interface ConfirmRequest {
  title: string
  message: string
  confirmLabel: string
  onConfirm: () => void
}

export interface HostControls {
  game: GameId
  games: GameInfo[]
  roundState: string
  loveLetter: LoveLetterView | null
  werewolf: WerewolfView | null
  playerCount: number
  guessedCount: number
  scoreCount: number
  onSelectGame: (game: GameId) => void
  onStartRound: () => void
  onReveal: () => void
  onNewRound: () => void
  onStartMatch: () => void
  onNextRound: () => void
  onNewMatch: () => void
  onSetWwDeck: (roles: string[], centerCount: number) => void
  onResetWwDeck: () => void
  onStartWwMatch: () => void
  onStartWwVote: () => void
  onFinishWwVote: () => void
  onNewWwMatch: () => void
  onResetScores: () => void
}

const FOCUSABLE =
  'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

/** Keeps keyboard focus inside the panel and returns it when the panel closes. */
function useFocusTrap(ref: RefObject<HTMLElement | null>) {
  useEffect(() => {
    const node = ref.current
    if (!node) return
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null
    const items = () =>
      Array.from(node.querySelectorAll<HTMLElement>(FOCUSABLE)).filter(
        (element) => element.offsetParent !== null || element === document.activeElement,
      )
    const firstItem = items()[0]
    firstItem?.focus()
    function onKey(event: KeyboardEvent) {
      if (event.key !== 'Tab') return
      const list = items()
      if (list.length === 0) return
      const first = list[0]
      const last = list[list.length - 1]
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault()
        last.focus()
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault()
        first.focus()
      }
    }
    node.addEventListener('keydown', onKey)
    return () => {
      node.removeEventListener('keydown', onKey)
      if (previous && document.contains(previous)) previous.focus()
    }
  }, [ref])
}

function useEscape(onClose: () => void) {
  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onClose])
}

function DrawerFrame({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const asideRef = useRef<HTMLElement | null>(null)
  useEscape(onClose)
  useFocusTrap(asideRef)
  return (
    <div className="drawer-layer" role="dialog" aria-modal="true" aria-label={title}>
      <button type="button" className="drawer-backdrop" aria-label="Close" tabIndex={-1} onClick={onClose} />
      <aside className="drawer" ref={asideRef}>
        <div className="row">
          <h2>{title}</h2>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="Close panel">
            Close
          </button>
        </div>
        {children}
      </aside>
    </div>
  )
}

function GameOption({
  active,
  label,
  onClick,
}: {
  active: boolean
  label: string
  onClick: () => void
}) {
  return (
    <button
      type="button"
      className={active ? 'secondary grow-btn game-btn active-option' : 'secondary grow-btn game-btn'}
      disabled={active}
      aria-pressed={active}
      onClick={onClick}
    >
      {label}
    </button>
  )
}

function HostControlsSection({ host }: { host: HostControls }) {
  const ll = host.loveLetter
  const llPhase = ll?.phase ?? 'LOBBY'
  const ww = host.werewolf
  const wwPhase = ww?.phase ?? 'LOBBY'
  const canSwitchGame =
    host.roundState === 'LOBBY' &&
    (llPhase === 'LOBBY' || llPhase === 'MATCH_OVER') &&
    (wwPhase === 'LOBBY' || wwPhase === 'REVEALED')
  const inPlay =
    (host.game === 'SECRET_NUMBER' && host.roundState === 'GUESSING') ||
    (host.game === 'LOVE_LETTER' && llPhase === 'PLAYING') ||
    (host.game === 'WEREWOLF' && wwPhase !== 'LOBBY' && wwPhase !== 'REVEALED')
  const roundWinnerNames = (ll?.roundWinnerSeatIds ?? []).map(
    (id) => ll?.seatNames?.[id] ?? 'Player',
  )
  const matchWinnerName = ll?.matchWinnerSeatId
    ? (ll?.seatNames?.[ll.matchWinnerSeatId] ?? 'Player')
    : null
  const wwWinnerNames = (ww?.winnerSeatIds ?? []).map(
    (id) => ww?.seatNames?.[id] ?? 'Player',
  )
  const wwCatalog = ww?.roleCatalog ?? []
  const wwCounts: Record<string, number> = {}
  for (const roleId of ww?.deckRoles ?? []) {
    wwCounts[roleId] = (wwCounts[roleId] ?? 0) + 1
  }
  const wwCenterCount = WW_MAX_CENTER
  const wwPlayerCards = (ww?.deckRoles.length ?? 0) - wwCenterCount
  const wwParticipants = Math.min(host.playerCount, WW_MAX_PLAYERS)
  const wwCardsNeeded = wwParticipants + wwCenterCount
  const wwDeckOk =
    wwPhase === 'LOBBY' &&
    ww != null &&
    ww.centerCount === wwCenterCount &&
    wwParticipants >= WW_MIN_PLAYERS &&
    ww.deckRoles.length === wwCardsNeeded &&
    wwPlayerCards >= WW_MIN_PLAYERS &&
    wwPlayerCards <= WW_MAX_PLAYERS &&
    (wwCounts.WEREWOLF ?? 0) >= 1

  function changeRoleCount(roleId: string, delta: number) {
    if (!ww) return
    const next = { ...wwCounts }
    next[roleId] = (next[roleId] ?? 0) + delta
    const roles = wwCatalog.flatMap((info) =>
      Array.from({ length: next[info.id] ?? 0 }, () => info.id),
    )
    host.onSetWwDeck(roles, wwCenterCount)
  }

  return (
    <section className="guide-section">
      <h3>Host controls</h3>
      <p className="small">
        {inPlay
          ? 'You cannot change the game or kick a player during a round or match.'
          : 'Start rounds and choose the game here. The phone only keeps the room open.'}
      </p>

      {canSwitchGame ? (
        <div className="stack">
          <p className="field">Game</p>
          <div className="row row-wrap">
            {host.games.map((game) => (
              <GameOption
                key={game.id}
                active={host.game === game.id}
                label={game.name}
                onClick={() => host.onSelectGame(game.id)}
              />
            ))}
          </div>
        </div>
      ) : null}

      {host.game === 'SECRET_NUMBER' ? (
        <div className="stack">
          <h3>Secret Number</h3>
          <p className="small">
            {host.roundState === 'LOBBY'
              ? 'Start a round when players are ready.'
              : host.roundState === 'GUESSING'
                ? `${host.guessedCount} of ${host.playerCount} players guessed.`
                : 'Round revealed. Start a new round when ready.'}
          </p>
          <button
            type="button"
            className="primary"
            disabled={host.roundState !== 'LOBBY'}
            onClick={host.onStartRound}
          >
            Start round
          </button>
          <button
            type="button"
            className="secondary"
            disabled={host.roundState !== 'GUESSING'}
            onClick={host.onReveal}
          >
            Reveal
          </button>
          <button
            type="button"
            className="secondary"
            disabled={host.roundState !== 'REVEALED'}
            onClick={host.onNewRound}
          >
            New round
          </button>
        </div>
      ) : null}

      {host.game === 'LOVE_LETTER' ? (
        <div className="stack">
          <h3>Love Letter</h3>
          <p className="small">
            {llPhase === 'PLAYING'
              ? `Round ${ll?.roundNumber ?? 0} in play.`
              : llPhase === 'ROUND_OVER'
                ? `Round ${ll?.roundNumber ?? 0} over.`
                : llPhase === 'MATCH_OVER'
                  ? 'Match over.'
                  : `Lobby. First to ${ll?.tokenTarget ?? 7} tokens wins.`}
          </p>
          {roundWinnerNames.length > 0 && llPhase === 'ROUND_OVER' ? (
            <p className="ok">Round winner: {roundWinnerNames.join(', ')}</p>
          ) : null}
          {matchWinnerName && llPhase === 'MATCH_OVER' ? (
            <p className="ok">Match winner: {matchWinnerName}</p>
          ) : null}
          {ll && ll.activeSeatIds.length > 0 ? (
            <ul className="players compact">
              {ll.activeSeatIds.map((id) => (
                <li key={id}>
                  <span className="avatar">
                    {(ll.seatNames?.[id] ?? 'Player').slice(0, 1).toUpperCase()}
                  </span>
                  <span className="grow">{ll.seatNames?.[id] ?? 'Player'}</span>
                  <span className="chip">
                    {ll.tokens[id] ?? 0}/{ll.tokenTarget}
                  </span>
                </li>
              ))}
            </ul>
          ) : null}
          <button
            type="button"
            className="primary"
            disabled={llPhase !== 'LOBBY' || host.playerCount < 2}
            onClick={host.onStartMatch}
          >
            Start match
          </button>
          <button
            type="button"
            className="secondary"
            disabled={llPhase !== 'ROUND_OVER'}
            onClick={host.onNextRound}
          >
            Next round
          </button>
          <button
            type="button"
            className="secondary"
            disabled={llPhase !== 'ROUND_OVER' && llPhase !== 'MATCH_OVER'}
            onClick={host.onNewMatch}
          >
            New match
          </button>
          {llPhase === 'LOBBY' ? (
            <p className="small">
              {host.playerCount < 2
                ? 'At least 2 players must be connected to start.'
                : `The first ${Math.min(host.playerCount, LL_MAX_PLAYERS)} connected players play. The rest watch.`}
            </p>
          ) : null}
        </div>
      ) : null}

      {host.game === 'WEREWOLF' ? (
        <div className="stack">
          <h3>Werewolf</h3>
          <p className="small">
            {wwPhase === 'NIGHT'
              ? 'Night is in progress. Each role acts on its own phone.'
              : wwPhase === 'DISCUSSION'
                ? 'Day discussion is open. Start the vote when the table is ready.'
                : wwPhase === 'VOTE'
                  ? `${ww?.votedSeatIds.length ?? 0} of ${ww?.activeSeatIds.length ?? 0} players voted.`
                  : wwPhase === 'REVEALED'
                    ? 'Match revealed. Start a new match when ready.'
                    : `Lobby. ${WW_MIN_PLAYERS} to ${WW_MAX_PLAYERS} players take part.`}
          </p>
          {wwPhase === 'REVEALED' && ww?.winningSide ? (
            <p className="ok">
              {ww.outcomeTitle ?? 'Match revealed.'}
              {wwWinnerNames.length > 0
                ? ` Winners: ${wwWinnerNames.join(', ')}.`
                : ' No player scores this match.'}
            </p>
          ) : null}
          {ww && ww.activeSeatIds.length > 0 ? (
            <ul className="players compact">
              {ww.activeSeatIds.map((id) => {
                const finalCard = ww.finalRoles.find((card) => card.seatId === id)
                return (
                  <li key={id}>
                    <span className="avatar">
                      {(ww.seatNames?.[id] ?? 'Player').slice(0, 1).toUpperCase()}
                    </span>
                    <span className="grow">{ww.seatNames?.[id] ?? 'Player'}</span>
                    {finalCard ? (
                      <span className="chip">{wwRoleName(wwCatalog, finalCard.role)}</span>
                    ) : null}
                  </li>
                )
              })}
            </ul>
          ) : null}
          {wwPhase === 'LOBBY' && ww ? (
            <div className="stack">
              <p className="field">Cards for this match</p>
              <p className="small">
                Choose the deck before every match. Everyone can see the chosen cards. There are
                always {wwCenterCount} center cards, so choose {wwCenterCount} more cards than the
                number of players. Center cards are cards nobody holds at the start.
              </p>
              {wwCatalog.map((info) => {
                const count = wwCounts[info.id] ?? 0
                return (
                  <div className="row" key={info.id}>
                    <span className="grow">{info.name}</span>
                    <button
                      type="button"
                      className="icon-btn"
                      aria-label={`Remove one ${info.name}`}
                      disabled={count <= 0 || wwPlayerCards <= WW_MIN_PLAYERS}
                      onClick={() => changeRoleCount(info.id, -1)}
                    >
                      −
                    </button>
                    <span className="chip">{count}</span>
                    <button
                      type="button"
                      className="icon-btn"
                      aria-label={`Add one ${info.name}`}
                      disabled={count >= info.maxCount || wwPlayerCards >= WW_MAX_PLAYERS}
                      onClick={() => changeRoleCount(info.id, 1)}
                    >
                      +
                    </button>
                  </div>
                )
              })}
              <div className="row">
                <span className="grow">Center cards (always {wwCenterCount})</span>
                <span className="chip">{wwCenterCount}</span>
              </div>
              <p className="small">
                {wwPlayerCards} player cards and {wwCenterCount} center cards. {wwParticipants}{' '}
                players will take part, so {wwCardsNeeded} cards are needed.
              </p>
              {!wwDeckOk ? (
                <p className="notice">
                  Adjust the cards until there are {wwCenterCount} center cards, the total matches the
                  players, and at least one Werewolf is in the deck. You can tap Default deck to fix
                  the deck.
                </p>
              ) : null}
              <button type="button" className="secondary" onClick={host.onResetWwDeck}>
                Default deck
              </button>
            </div>
          ) : null}
          <button
            type="button"
            className="primary"
            disabled={wwPhase !== 'LOBBY' || !wwDeckOk}
            onClick={host.onStartWwMatch}
          >
            Start match
          </button>
          <button
            type="button"
            className="secondary"
            disabled={wwPhase !== 'DISCUSSION'}
            onClick={host.onStartWwVote}
          >
            Start vote
          </button>
          <button
            type="button"
            className="secondary"
            disabled={wwPhase !== 'VOTE'}
            onClick={host.onFinishWwVote}
          >
            Finish vote
          </button>
          <button
            type="button"
            className="secondary"
            disabled={wwPhase !== 'REVEALED'}
            onClick={host.onNewWwMatch}
          >
            New match
          </button>
          {wwPhase === 'LOBBY' ? (
            <p className="small">
              {host.playerCount < WW_MIN_PLAYERS
                ? `At least ${WW_MIN_PLAYERS} players must be connected to start.`
                : `The first ${Math.min(host.playerCount, WW_MAX_PLAYERS)} connected players play. The rest watch.`}
            </p>
          ) : null}
          {wwPhase === 'NIGHT' ? (
            <p className="small">
              The host does not see roles. The night moves on by itself after each role acts.
            </p>
          ) : null}
        </div>
      ) : null}

      <div className="stack">
        <button type="button" className="secondary" onClick={host.onResetScores}>
          Reset scoreboard
        </button>
        <p className="small">
          {host.scoreCount === 0
            ? 'The scoreboard is empty. Wins are added for each game.'
            : 'This clears every win for every game in this room. It cannot be undone.'}
        </p>
      </div>
    </section>
  )
}

interface PlayersDrawerProps {
  players: PlayerView[]
  seatId: string | null
  myName: string
  canAct: boolean
  youAreHost: boolean
  kickDisabled: boolean
  kickDisabledReason: string
  host: HostControls | null
  alertsEnabled: boolean
  shareLabel: string
  onToggleAlerts: () => void
  onShare: () => void
  onRename: (newName: string) => void
  onKick: (player: PlayerView) => void
  onLeave: () => void
  onClose: () => void
}

export function PlayersDrawer({
  players,
  seatId,
  myName,
  canAct,
  youAreHost,
  kickDisabled,
  kickDisabledReason,
  host,
  alertsEnabled,
  shareLabel,
  onToggleAlerts,
  onShare,
  onRename,
  onKick,
  onLeave,
  onClose,
}: PlayersDrawerProps) {
  const [draft, setDraft] = useState(myName)
  useEffect(() => {
    setDraft(myName)
  }, [myName])
  const trimmed = draft.trim()
  const canRename = canAct && trimmed.length > 0 && trimmed !== myName && trimmed.length <= 24

  return (
    <DrawerFrame title={youAreHost ? 'Host' : `Players (${players.length})`} onClose={onClose}>
      {host ? <HostControlsSection host={host} /> : null}

      <section className="guide-section">
        <h3>Players ({players.length})</h3>
        {players.length === 0 ? (
          <p className="small">No players are connected yet.</p>
        ) : (
          <ul className="players compact">
            {players.map((player) => (
              <li key={player.seatId}>
                <span className="avatar">{player.name.slice(0, 1).toUpperCase()}</span>
                <span className="grow">
                  {player.name}
                  {player.seatId === seatId ? ' (you)' : ''}
                </span>
                {canAct && youAreHost && player.seatId !== seatId ? (
                  <button
                    type="button"
                    className="small-btn danger-text"
                    onClick={() => onKick(player)}
                    disabled={kickDisabled}
                    title={kickDisabled ? kickDisabledReason : undefined}
                  >
                    Kick
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
        {youAreHost && canAct ? (
          <p className="small">
            {kickDisabled
              ? kickDisabledReason
              : 'You can kick a player when no round is in play.'}
          </p>
        ) : null}
      </section>

      {canAct ? (
        <section className="guide-section">
          <h3>Your name</h3>
          <form
            className="form"
            onSubmit={(event) => {
              event.preventDefault()
              if (canRename) onRename(trimmed)
            }}
          >
            <label className="field" htmlFor="rename-input">
              Display name
            </label>
            <div className="row">
              <input
                id="rename-input"
                value={draft}
                maxLength={24}
                autoComplete="off"
                autoCapitalize="words"
                onChange={(event) => setDraft(event.target.value)}
              />
              <button type="submit" className="secondary" disabled={!canRename}>
                Save name
              </button>
            </div>
            <p className="small">You keep your seat, cards and score. Others see the new name at once.</p>
          </form>
        </section>
      ) : null}

      {canAct ? (
        <section className="guide-section">
          <h3>Invite more players</h3>
          <button type="button" className="secondary" onClick={onShare}>
            {shareLabel || 'Share room link'}
          </button>
          <p className="small">Sends the room link with your phone’s share menu, or copies it.</p>
        </section>
      ) : null}

      <section className="guide-section">
        <h3>Turn alerts</h3>
        <button
          type="button"
          role="switch"
          aria-checked={alertsEnabled}
          className={alertsEnabled ? 'switch on' : 'switch'}
          onClick={onToggleAlerts}
        >
          <span className="switch-track" aria-hidden="true">
            <span className="switch-thumb" />
          </span>
          <span>Vibrate when it is my turn</span>
        </button>
        <p className="small">
          Your phone vibrates when your turn or your vote is needed. It may not work when the phone is
          on silent.
        </p>
      </section>

      {canAct ? (
        <button type="button" className="danger" onClick={onLeave}>
          Leave room
        </button>
      ) : (
        <p className="small">Reconnect to the room to leave your seat.</p>
      )}
    </DrawerFrame>
  )
}

const HOW_TO_PLAY: Record<GameId, string[]> = {
  SECRET_NUMBER: [
    'The host starts a round. A secret number from 1 to 100 is chosen, and nobody sees it yet.',
    'Move the slider or tap − and + to pick your guess. Tap Guess to send it.',
    'Your guess is locked. Wait for the reveal.',
    'When the host reveals the number, the closest guess wins the round.',
  ],
  LOVE_LETTER: [
    'Each player holds one card. On your turn you draw a second card and play one of the two.',
    'The banner at the top of the game shows what to do now. Tap a card to lift it and read its rule.',
    'If the card needs a target or a guess, choose it in the panel. Then tap Play. The card moves to the center table and the result shows there.',
    'The round ends when only one player is left, or when the deck runs out. The round winner gains one token.',
    'The first player to reach the token target wins the match.',
  ],
  WEREWOLF: [
    'Look at your role card at the start of the night. Do not show your screen to others.',
    'At night, do the action on your screen when your turn comes. Wait quietly at other times.',
    'Day breaks. Talk with the table. You may say anything, including what you saw.',
    'Vote for a player or vote to skip. When every player has voted, the votes are revealed.',
    'Read the result. It shows who won and why.',
  ],
}

function HowToPlay({ game }: { game: GameId }) {
  return (
    <section className="guide-section how-to-play">
      <ol className="guide-list">
        {HOW_TO_PLAY[game].map((step, index) => (
          <li key={index}>{step}</li>
        ))}
      </ol>
    </section>
  )
}

export function InfoDrawer({
  game,
  roleCatalog,
  cardCatalog,
  tab,
  onTabChange,
  onClose,
}: {
  game: GameId
  roleCatalog: WwRoleInfo[]
  cardCatalog: LlCardInfo[]
  tab: InfoTabKind
  onTabChange: (tab: InfoTabKind) => void
  onClose: () => void
}) {
  return (
    <DrawerFrame title="Rules" onClose={onClose}>
      <div className="tabs" role="tablist" aria-label="Rules sections">
        {INFO_TABS.map((item) => (
          <button
            key={item.id}
            type="button"
            role="tab"
            id={`info-tab-${item.id}`}
            aria-selected={tab === item.id}
            aria-controls="info-tab-panel"
            className={tab === item.id ? 'tab selected' : 'tab'}
            onClick={() => onTabChange(item.id)}
          >
            {item.label}
          </button>
        ))}
      </div>
      <div id="info-tab-panel" role="tabpanel" aria-labelledby={`info-tab-${tab}`} className="tab-panel">
      {tab === 'how' ? <HowToPlay game={game} /> : null}
      {tab === 'rules' ? (
        <>
      {game === 'LOVE_LETTER' ? (
        <>
          <section className="guide-section">
            <h3>Love Letter rules</h3>
            <ul className="guide-list">
              <li>2 to 4 players take part in a match. Extra guests watch.</li>
              <li>Each round every player holds one card. On your turn you draw a second card and play one of the two.</li>
              <li>Play the card text. Players who are out of the round cannot be targeted.</li>
              <li>If only one player is left in the round, they win it. If the deck runs out, the highest card in hand wins; ties use the highest total of discarded cards.</li>
              <li>The round winner gets one token. The first player to reach the token target wins the match: 7 tokens for 2 players, 5 for 3 players, 4 for 4 players.</li>
              <li>The winner of a round starts the next round.</li>
              <li>Priest notes are private and stay until the round ends. A note can go out of date if that hand changes.</li>
            </ul>
          </section>
          <section className="guide-section">
            <h3>Cards</h3>
            <ul className="guide-list">
              {[...cardCatalog]
                .sort((a, b) => a.value - b.value)
                .map((card) => (
                  <li key={card.value}>
                    <strong>
                      {card.value} · {card.name}
                    </strong>
                    : {card.text}
                  </li>
                ))}
            </ul>
          </section>
        </>
      ) : null}

      {game === 'SECRET_NUMBER' ? (
        <section className="guide-section">
          <h3>Secret Number rules</h3>
          <ul className="guide-list">
            <li>The host starts a round and picks a secret number from 1 to 100.</li>
            <li>Every player guesses one number. The number stays secret until the reveal.</li>
            <li>The host reveals the target. The closest guess wins the round.</li>
            <li>The host phone never sees the secret number until the reveal.</li>
          </ul>
        </section>
      ) : null}

      {game === 'WEREWOLF' ? (
        <>
          <section className="guide-section">
            <h3>Werewolf rules</h3>
            <ul className="guide-list">
              <li>3 to 10 players take part in a match. Extra guests watch.</li>
              <li>Every player gets one secret role on their own phone. Do not show your phone to others.</li>
              <li>The host chooses the deck before every match: 3 more cards than the number of players. Players see the chosen cards. 3 cards always go in the center.</li>
              <li>Night: roles act in order on their own phone. Other players wait quietly.</li>
              <li>The Werewolves learn the other Werewolves. A lone Werewolf may look at one center card or skip.</li>
              <li>The Seer looks at one other player’s card, or at two center cards.</li>
              <li>The Robber may swap their card with another player, then sees their new card.</li>
              <li>The Troublemaker may swap the cards of two other players. Nobody is told and the Troublemaker does not look.</li>
              <li>The Drunk must swap their card with one center card. Nobody is told and the Drunk does not look.</li>
              <li>The Insomniac looks at their own card after all swaps.</li>
              <li>Day: talk with the table. Then every player votes for another player or votes to skip. A skip vote means no one is voted out.</li>
              <li>If more than half of the players vote to skip, no one is voted out. If the top vote is a tie, no one is voted out.</li>
              <li>
                If exactly one player has the most votes and holds the Tanner card, the Tanner wins
                alone. The Tanner is on its own team.
              </li>
              <li>If exactly one player has the most votes and holds a Werewolf card, the village wins.</li>
              <li>
                If no player holds a Werewolf card and no one is voted out, the village wins. If no
                player holds a Werewolf card and someone is voted out, the village loses and no player
                scores.
              </li>
              <li>Otherwise, when no Tanner is voted out and a player holds a Werewolf card, the Werewolves win.</li>
              <li>All players whose final card is on the winning side win the match and gain one score. The Tanner only wins if voted out.</li>
              <li>The center cards are revealed at the end.</li>
            </ul>
          </section>
          <section className="guide-section">
            <h3>Werewolf roles</h3>
            <ul className="guide-list">
              {roleCatalog.map((role) => (
                <li key={role.id}>
                  <strong>{role.name}</strong>: {role.text}
                </li>
              ))}
            </ul>
          </section>
          <section className="guide-section">
            <h3>Night order</h3>
            <ul className="guide-list">
              {roleCatalog
                .filter((role) => role.actsAtNight)
                .sort((a, b) => a.nightOrder - b.nightOrder)
                .map((role, index) => (
                  <li key={role.id}>
                    {index + 1}. {role.name}
                  </li>
                ))}
            </ul>
          </section>
        </>
      ) : null}

        </>
      ) : null}
      {tab === 'room' ? (
        <>
      <section className="guide-section">
        <h3>How this room works</h3>
        <ul className="guide-list">
          <li>No account and no internet are needed. Stay on the same Wi-Fi as the connector phone.</li>
          <li>The first player who joins a room is its host. When the host leaves, the next player becomes host.</li>
          <li>Your name and seat are saved on this phone. If the connection drops, the page rejoins on its own.</li>
          <li>Opening the room link in a newer tab moves your seat to that tab.</li>
          <li>You can change your name in the Players panel without losing your seat, cards or score.</li>
          <li>
            In Love Letter every turn has a 60 second timer. If the player does not play in time, the
            server plays a random legal move for them. This keeps the game moving when someone is
            disconnected.
          </li>
          <li>The host can remove (kick) a player only when no round or match is in play.</li>
          <li>The host controls the room from the Host panel in this page. The connector phone only keeps the room open.</li>
          <li>Scores are saved per room and per game, and stay after the connector restarts hosting.</li>
        </ul>
      </section>

      <section className="guide-section">
        <h3>More games</h3>
        <p className="small">
          Werewolf is the third game. Future games will add their own rules here.
        </p>
      </section>
        </>
      ) : null}
      </div>
    </DrawerFrame>
  )
}

export function ScoresDrawer({
  games,
  scoreboard,
  currentGame,
  canReset,
  onResetScores,
  onClose,
}: {
  games: GameInfo[]
  scoreboard: ScoreboardView
  currentGame: GameId
  canReset: boolean
  onResetScores: () => void
  onClose: () => void
}) {
  const [selected, setSelected] = useState<GameId>(() =>
    games.some((game) => game.id === currentGame) ? currentGame : (games[0]?.id ?? currentGame),
  )
  const game = games.find((item) => item.id === selected) ?? games[0]
  const gameId = game?.id ?? selected
  const entries = game
    ? [...scoreboard.entries]
        .filter((entry) => (entry.wins[game.id] ?? 0) > 0)
        .sort(
          (a, b) =>
            (b.wins[game.id] ?? 0) - (a.wins[game.id] ?? 0) ||
            a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }),
        )
    : []

  return (
    <DrawerFrame title="Scores" onClose={onClose}>
      <div className="stack">
        <label className="field" htmlFor="scores-game">
          Leaderboard
        </label>
        <select
          id="scores-game"
          className="select"
          value={gameId}
          onChange={(event) => setSelected(event.target.value as GameId)}
        >
          {games.map((item) => (
            <option key={item.id} value={item.id}>
              {item.name}
            </option>
          ))}
        </select>
      </div>
      {games.length === 0 ? (
        <p className="small">No games are open in this room yet.</p>
      ) : entries.length === 0 ? (
        <p className="small">No wins yet for {game?.name ?? 'this game'}.</p>
      ) : (
        <ol className="players compact score-list">
          {entries.map((entry, index) => (
            <li key={entry.playerId}>
              <span className={index === 0 ? 'rank top' : 'rank'} aria-label={`Rank ${index + 1}`}>
                {index + 1}
              </span>
              <span className="grow">{entry.name}</span>
              <span className="chip">
                {entry.wins[gameId] ?? 0} {(entry.wins[gameId] ?? 0) === 1 ? 'win' : 'wins'}
              </span>
            </li>
          ))}
        </ol>
      )}
      <p className="small">
        Each game has its own leaderboard. Scores are saved for this room and stay when hosting restarts.
      </p>
      {canReset ? (
        <div className="stack">
          <button type="button" className="secondary" onClick={onResetScores}>
            Reset scoreboard
          </button>
          <p className="small">Clears every win for every game in this room. It cannot be undone.</p>
        </div>
      ) : null}
    </DrawerFrame>
  )
}

function CheckIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="18"
      height="18"
      fill="none"
      stroke="currentColor"
      strokeWidth="3"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M5 12.5 L10 17.5 L19 7" />
    </svg>
  )
}

function PencilIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="12"
      height="12"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.4"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M4 20 L5 15 L16 4 L20 8 L9 19 Z" />
      <path d="M14 6 L18 10" />
    </svg>
  )
}

interface ColorDraft {
  hex: string
  r: string
  g: string
  b: string
  a: string
}

function makeDraft(value: string): ColorDraft {
  const rgba = hexToRgba(value)
  return { hex: value, r: String(rgba.r), g: String(rgba.g), b: String(rgba.b), a: String(rgba.a) }
}

function draftToHex(draft: ColorDraft): string | null {
  const parts = [draft.r, draft.g, draft.b, draft.a].map((part) => Number(part))
  if (parts.some((part) => !Number.isInteger(part) || part < 0 || part > 255)) return null
  return rgbaToHex({ r: parts[0], g: parts[1], b: parts[2], a: parts[3] })
}

function ColorEditor({
  label,
  value,
  onChange,
  onDone,
}: {
  label: string
  value: string
  onChange: (hex: string) => void
  onDone: () => void
}) {
  const [draft, setDraft] = useState<ColorDraft>(() => makeDraft(value))
  const lastRef = useRef(value)

  useEffect(() => {
    if (value !== lastRef.current) {
      lastRef.current = value
      setDraft(makeDraft(value))
    }
  }, [value])

  function emit(next: string) {
    lastRef.current = next
    onChange(next)
  }

  function changeHex(raw: string) {
    const clean = raw.trim()
    const candidate = clean.startsWith('#') ? clean : `#${clean}`
    if (isHexColor(candidate)) {
      const next = candidate.toLowerCase()
      setDraft({ ...makeDraft(next), hex: clean })
      emit(next)
    } else {
      setDraft((current) => ({ ...current, hex: clean }))
    }
  }

  function changeChannel(key: 'r' | 'g' | 'b' | 'a', raw: string) {
    const digits = raw.replace(/[^0-9]/g, '').slice(0, 3)
    const nextDraft = { ...draft, [key]: digits }
    const hex = draftToHex(nextDraft)
    setDraft(hex ? { ...nextDraft, hex } : nextDraft)
    if (hex) emit(hex)
  }

  return (
    <div className="color-editor">
      <div className="color-editor-top">
        <span className="color-preview" aria-hidden="true">
          <span style={{ background: value }} />
        </span>
        <label className="color-hex">
          <span className="field">Hex</span>
          <input
            value={draft.hex}
            onChange={(event) => changeHex(event.target.value)}
            maxLength={9}
            spellCheck={false}
            autoComplete="off"
            autoCapitalize="characters"
            aria-label={`${label} hex code`}
          />
        </label>
      </div>
      <div className="rgba-grid">
        {(['r', 'g', 'b', 'a'] as const).map((key) => (
          <label className="rgba-field" key={key}>
            <span>{key.toUpperCase()}</span>
            <input
              inputMode="numeric"
              value={draft[key]}
              onChange={(event) => changeChannel(key, event.target.value)}
              maxLength={3}
              aria-label={`${label} ${key.toUpperCase()}`}
            />
          </label>
        ))}
      </div>
      <div className="row color-editor-foot">
        <p className="small">A is alpha. 255 is solid, 0 is clear.</p>
        <button type="button" className="small-btn" onClick={onDone}>
          Done
        </button>
      </div>
    </div>
  )
}

function ColorRow({
  label,
  swatches,
  value,
  editing,
  onPick,
  onToggleEdit,
  children,
}: {
  label: string
  swatches: ThemeSwatch[]
  value: string
  editing: boolean
  onPick: (hex: string) => void
  onToggleEdit: () => void
  children: ReactNode
}) {
  const current = value.toLowerCase()
  return (
    <section className="guide-section">
      <h3>{label}</h3>
      <div className="swatch-row" role="group" aria-label={`${label} colors`}>
        {swatches.map((swatch) => {
          const selected = current === swatch.hex.toLowerCase()
          return (
            <button
              key={swatch.id}
              type="button"
              className={selected ? 'swatch selected' : 'swatch'}
              style={{ background: swatch.hex, color: inkOn(swatch.hex) }}
              aria-label={`${swatch.name} ${label.toLowerCase()}`}
              aria-pressed={selected}
              title={swatch.name}
              onClick={() => onPick(swatch.hex)}
            >
              {selected ? <CheckIcon /> : null}
            </button>
          )
        })}
        <button
          type="button"
          className={editing ? 'swatch swatch-custom editing' : 'swatch swatch-custom'}
          aria-label={`Custom ${label.toLowerCase()} color`}
          aria-pressed={editing}
          title="Custom color"
          onClick={onToggleEdit}
        >
          <span className="swatch-rainbow" aria-hidden="true" />
          <span className="swatch-pencil" aria-hidden="true">
            <PencilIcon />
          </span>
        </button>
      </div>
      {editing ? children : null}
    </section>
  )
}

export function ThemeDrawer({
  theme,
  onChange,
  onClose,
}: {
  theme: ThemeState
  onChange: (theme: ThemeState) => void
  onClose: () => void
}) {
  const [editing, setEditing] = useState<'background' | 'accent' | null>(null)

  function setColors(background: string, accent: string) {
    const preset = THEME_PRESETS.find(
      (item) =>
        item.background.toLowerCase() === background.toLowerCase() &&
        item.accent.toLowerCase() === accent.toLowerCase(),
    )
    onChange({ presetId: preset?.id ?? null, background, accent })
  }

  return (
    <DrawerFrame title="Theme" onClose={onClose}>
      <p className="small">Pick a background color and an accent color. Text stays easy to read.</p>
      <ColorRow
        label="Background"
        swatches={BACKGROUND_SWATCHES}
        value={theme.background}
        editing={editing === 'background'}
        onPick={(hex) => {
          setEditing(null)
          setColors(hex, theme.accent)
        }}
        onToggleEdit={() => setEditing((current) => (current === 'background' ? null : 'background'))}
      >
        <ColorEditor
          label="Background"
          value={theme.background}
          onChange={(hex) => setColors(hex, theme.accent)}
          onDone={() => setEditing(null)}
        />
      </ColorRow>
      <ColorRow
        label="Accent"
        swatches={ACCENT_SWATCHES}
        value={theme.accent}
        editing={editing === 'accent'}
        onPick={(hex) => {
          setEditing(null)
          setColors(theme.background, hex)
        }}
        onToggleEdit={() => setEditing((current) => (current === 'accent' ? null : 'accent'))}
      >
        <ColorEditor
          label="Accent"
          value={theme.accent}
          onChange={(hex) => setColors(theme.background, hex)}
          onDone={() => setEditing(null)}
        />
      </ColorRow>
      <div className="stack">
        <button
          type="button"
          className="secondary"
          onClick={() => {
            setEditing(null)
            setColors(THEME_PRESETS[0].background, THEME_PRESETS[0].accent)
          }}
        >
          Reset to {THEME_PRESETS[0].name}
        </button>
      </div>
    </DrawerFrame>
  )
}

export function ConfirmDialog({ request, onCancel }: { request: ConfirmRequest; onCancel: () => void }) {
  const dialogRef = useRef<HTMLDivElement | null>(null)
  useEscape(onCancel)
  useFocusTrap(dialogRef)
  return (
    <div className="drawer-layer dialog-layer" role="alertdialog" aria-modal="true" aria-label={request.title}>
      <button type="button" className="drawer-backdrop" aria-label="Cancel" tabIndex={-1} onClick={onCancel} />
      <div className="dialog" ref={dialogRef}>
        <h2>{request.title}</h2>
        <p className="small">{request.message}</p>
        <div className="row">
          <button type="button" className="secondary grow-btn" onClick={onCancel}>
            Cancel
          </button>
          <button type="button" className="danger grow-btn" onClick={request.onConfirm}>
            {request.confirmLabel}
          </button>
        </div>
      </div>
    </div>
  )
}
