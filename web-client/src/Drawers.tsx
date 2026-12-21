import { useEffect, useRef, useState } from 'react'
import {
  WW_MAX_CENTER,
  WW_MAX_PLAYERS,
  WW_MIN_PLAYERS,
  type GameId,
  type GameInfo,
  type LlCardInfo,
  type PlayerView,
  type ScoreboardView,
  type WerewolfView,
  type WwRoleInfo,
} from './protocol'
import { useEscape, useFocusTrap } from './dialogHooks'
import { Icon } from './Icons'
import { Avatar, AvatarPicker, Sheet } from './TableShell'
import { CARD_COLORS } from './LoveLetterCards'
import { ROLE_COLORS } from './WerewolfCards'

export type DrawerKind = 'players' | 'info' | 'settings' | 'scores' | 'deck' | null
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

export { useEscape, useFocusTrap }

/** True when the host's Werewolf deck fits the connected players and has a Werewolf. */
export function werewolfDeckReady(ww: WerewolfView | null, playerCount: number): boolean {
  if (!ww || ww.phase !== 'LOBBY') return false
  const participants = Math.min(playerCount, WW_MAX_PLAYERS)
  const playerCards = ww.deckRoles.length - WW_MAX_CENTER
  return (
    ww.centerCount === WW_MAX_CENTER &&
    participants >= WW_MIN_PLAYERS &&
    ww.deckRoles.length === participants + WW_MAX_CENTER &&
    playerCards >= WW_MIN_PLAYERS &&
    playerCards <= WW_MAX_PLAYERS &&
    ww.deckRoles.includes('WEREWOLF')
  )
}

/** The Werewolf deck builder. The host opens it from the lobby, before a match starts. */
export function DeckDrawer({
  ww,
  playerCount,
  onSetDeck,
  onResetDeck,
  onStart,
  onClose,
}: {
  ww: WerewolfView | null
  playerCount: number
  onSetDeck: (roles: string[], centerCount: number) => void
  onResetDeck: () => void
  onStart: () => void
  onClose: () => void
}) {
  const catalog = ww?.roleCatalog ?? []
  const counts: Record<string, number> = {}
  for (const roleId of ww?.deckRoles ?? []) counts[roleId] = (counts[roleId] ?? 0) + 1
  const playerCards = (ww?.deckRoles.length ?? 0) - WW_MAX_CENTER
  const participants = Math.min(playerCount, WW_MAX_PLAYERS)
  const ready = werewolfDeckReady(ww, playerCount)

  function change(roleId: string, delta: number) {
    const next = { ...counts, [roleId]: (counts[roleId] ?? 0) + delta }
    const roles = catalog.flatMap((info) => Array.from({ length: next[info.id] ?? 0 }, () => info.id))
    onSetDeck(roles, WW_MAX_CENTER)
  }

  return (
    <Sheet title="Choose the cards" onClose={onClose}>
      <p className="tb-muted">
        One card for each player, plus {WW_MAX_CENTER} for the center. Everyone sees the chosen cards.
      </p>
      <ul className="tb-deck">
        {catalog.map((info) => {
          const count = counts[info.id] ?? 0
          return (
            <li key={info.id}>
              <span className="tb-seal" style={{ ['--ca' as string]: ROLE_COLORS[info.id] ?? '#7a6a55' }}>
                {info.name.slice(0, 1)}
              </span>
              <span className="tb-deck-name">{info.name}</span>
              <span className="tb-stepper">
                <button
                  type="button"
                  aria-label={`Remove one ${info.name}`}
                  disabled={count <= 0 || playerCards <= WW_MIN_PLAYERS}
                  onClick={() => change(info.id, -1)}
                >
                  <Icon name="remove" size={20} />
                </button>
                <b>{count}</b>
                <button
                  type="button"
                  aria-label={`Add one ${info.name}`}
                  disabled={count >= info.maxCount || playerCards >= WW_MAX_PLAYERS}
                  onClick={() => change(info.id, 1)}
                >
                  <Icon name="add" size={20} />
                </button>
              </span>
            </li>
          )
        })}
      </ul>
      <p className={ready ? 'tb-deck-sum ok' : 'tb-deck-sum'}>
        {ready
          ? `Ready: ${participants} players and ${WW_MAX_CENTER} center cards.`
          : `${participants} players need ${participants + WW_MAX_CENTER} cards in total, with at least one Werewolf. You have ${playerCards + WW_MAX_CENTER}.`}
      </p>
      <div className="tb-row-2 tb-sticky-foot">
        <button type="button" className="tb-ghost-sm" onClick={onResetDeck}>
          Default deck
        </button>
        <button type="button" className="tb-gold-sm" disabled={!ready} onClick={onStart}>
          Deal the cards
        </button>
      </div>
    </Sheet>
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
  shareLabel: string
  avatar: string
  onAvatar: (avatar: string) => void
  onShare: () => void
  onRename: (newName: string) => void
  onKick: (player: PlayerView) => void
  onLeave: () => void
  onClose: () => void
}

/** Your own profile: avatar, name, share and leave. The host also gets a list to remove players. */
export function PlayersDrawer({
  players,
  seatId,
  myName,
  canAct,
  youAreHost,
  kickDisabled,
  kickDisabledReason,
  shareLabel,
  avatar,
  onAvatar,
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
  const others = players.filter((player) => player.seatId !== seatId)
  const nameTaken = others.some((player) => player.name.trim().toLowerCase() === trimmed.toLowerCase())
  const canRename = canAct && trimmed.length > 0 && trimmed !== myName && trimmed.length <= 24 && !nameTaken

  return (
    <Sheet title="Profile" onClose={onClose}>
      {canAct ? (
        <>
          <AvatarPicker value={avatar} onChange={onAvatar} />
          <form
            className="tb-name-form"
            onSubmit={(event) => {
              event.preventDefault()
              if (canRename) onRename(trimmed)
            }}
          >
            <label htmlFor="rename-input">Your name</label>
            <div className="tb-name-row">
              <input
                id="rename-input"
                className="tb-input light"
                value={draft}
                maxLength={24}
                autoComplete="off"
                autoCapitalize="words"
                onChange={(event) => setDraft(event.target.value)}
              />
              <button type="submit" className="tb-gold-sm" disabled={!canRename}>
                Save
              </button>
            </div>
            {nameTaken ? (
              <p className="tb-hint-warn" role="alert">
                Someone at the table already uses that name.
              </p>
            ) : null}
          </form>
        </>
      ) : null}

      {youAreHost && canAct && others.length > 0 ? (
        <section className="tb-kick">
          <h3>Remove a player</h3>
          <ul>
            {others.map((player) => (
              <li key={player.seatId}>
                <Avatar id={player.seatId} name={player.name} />
                <span className="tb-board-name">{player.name}</span>
                <button
                  type="button"
                  className="tb-kick-btn"
                  onClick={() => onKick(player)}
                  disabled={kickDisabled}
                  title={kickDisabled ? kickDisabledReason : undefined}
                >
                  Kick
                </button>
              </li>
            ))}
          </ul>
          {kickDisabled ? <p className="tb-muted">{kickDisabledReason}</p> : null}
        </section>
      ) : null}

      {canAct ? (
        <div className="tb-row-2">
          <button type="button" className="tb-ghost-sm" onClick={onShare}>
            <Icon name="share" size={18} />
            {shareLabel || 'Share link'}
          </button>
          <button type="button" className="tb-leave-btn" onClick={onLeave}>
            <Icon name="logout" size={18} />
            Leave room
          </button>
        </div>
      ) : (
        <p className="tb-muted">Reconnect to the room to leave your seat.</p>
      )}
    </Sheet>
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
    <Sheet title="Rules" onClose={onClose}>
      <div className="tb-tabs" role="tablist" aria-label="Rules sections">
        {INFO_TABS.map((item) => (
          <button
            key={item.id}
            type="button"
            role="tab"
            id={`info-tab-${item.id}`}
            aria-selected={tab === item.id}
            aria-controls="info-tab-panel"
            className={tab === item.id ? 'tb-tab on' : 'tb-tab'}
            onClick={() => onTabChange(item.id)}
          >
            {item.label}
          </button>
        ))}
      </div>
      <div id="info-tab-panel" role="tabpanel" aria-labelledby={`info-tab-${tab}`} className="tb-guide">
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
            <ul className="tb-rule-cards">
              {[...cardCatalog]
                .sort((a, b) => a.value - b.value)
                .map((card) => (
                  <li key={card.value}>
                    <span className="tb-seal" style={{ ['--ca' as string]: CARD_COLORS[card.value] }}>
                      {card.value}
                    </span>
                    <span>
                      <strong>{card.name}</strong>
                      {card.text}
                    </span>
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
            <ul className="tb-rule-cards">
              {roleCatalog.map((role) => (
                <li key={role.id}>
                  <span className="tb-seal" style={{ ['--ca' as string]: ROLE_COLORS[role.id] ?? '#7a6a55' }}>
                    {role.name.slice(0, 1)}
                  </span>
                  <span>
                    <strong>{role.name}</strong>
                    {role.text}
                  </span>
                </li>
              ))}
            </ul>
          </section>
          <section className="guide-section">
            <h3>Night order</h3>
            <ol className="tb-night-order">
              {roleCatalog
                .filter((role) => role.actsAtNight)
                .sort((a, b) => a.nightOrder - b.nightOrder)
                .map((role) => (
                  <li key={role.id}>{role.name}</li>
                ))}
            </ol>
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
    </Sheet>
  )
}

export function ScoresDrawer({
  games,
  scoreboard,
  currentGame,
  players = [],
  canReset,
  onResetScores,
  onClose,
}: {
  games: GameInfo[]
  scoreboard: ScoreboardView
  currentGame: GameId
  /** Used to give each name the same avatar color as at the table. */
  players?: PlayerView[]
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
    <Sheet title="Scores" onClose={onClose}>
      {games.length > 1 ? (
        <label className="tb-select">
          <span>Leaderboard</span>
          <select value={gameId} onChange={(event) => setSelected(event.target.value as GameId)}>
            {games.map((item) => (
              <option key={item.id} value={item.id}>
                {item.name}
              </option>
            ))}
          </select>
          <Icon name="chevron" size={22} />
        </label>
      ) : null}
      {games.length === 0 ? (
        <p className="tb-muted">No games are open in this room yet.</p>
      ) : entries.length === 0 ? (
        <div className="tb-empty">
          <Icon name="trophy" size={40} />
          <p>No wins yet for {game?.name ?? 'this game'}.</p>
        </div>
      ) : (
        <ol className="tb-board">
          {entries.map((entry, index) => (
            <li key={entry.playerId} className={index === 0 ? 'first' : ''}>
              <span className="tb-rank" aria-label={`Rank ${index + 1}`}>
                {index === 0 ? <Icon name="trophy" size={18} /> : index + 1}
              </span>
              <Avatar id={players.find((p) => p.name === entry.name)?.seatId ?? entry.playerId} name={entry.name} />
              <span className="tb-board-name">{entry.name}</span>
              <span className="tb-wins">
                <b>{entry.wins[gameId] ?? 0}</b> {(entry.wins[gameId] ?? 0) === 1 ? 'win' : 'wins'}
              </span>
            </li>
          ))}
        </ol>
      )}
      <p className="tb-muted tb-foot">
        Each game has its own leaderboard. Scores are saved for this room and stay when hosting restarts.
      </p>
      {canReset ? (
        <button type="button" className="tb-ghost-sm tb-reset" onClick={onResetScores}>
          Reset scoreboard
        </button>
      ) : null}
    </Sheet>
  )
}

export function SettingsDrawer({
  alertsEnabled,
  reduceMotion,
  onToggleAlerts,
  onToggleReduceMotion,
  onClose,
}: {
  alertsEnabled: boolean
  reduceMotion: boolean
  onToggleAlerts: () => void
  onToggleReduceMotion: () => void
  onClose: () => void
}) {
  return (
    <Sheet title="Settings" onClose={onClose}>
      <div className="tb-settings">
        <button type="button" role="switch" aria-checked={alertsEnabled} className="tb-setting" onClick={onToggleAlerts}>
          <span className="tb-setting-text">
            <b>Vibrate on my turn</b>
            <small>Your phone vibrates when your turn or your vote is needed. It may not work when the phone is on silent.</small>
          </span>
          <span className={alertsEnabled ? 'tb-switch on' : 'tb-switch'} aria-hidden="true">
            <span />
          </span>
        </button>
        <button type="button" role="switch" aria-checked={reduceMotion} className="tb-setting" onClick={onToggleReduceMotion}>
          <span className="tb-setting-text">
            <b>Reduce motion</b>
            <small>Turns off card flights, pops and other animation.</small>
          </span>
          <span className={reduceMotion ? 'tb-switch on' : 'tb-switch'} aria-hidden="true">
            <span />
          </span>
        </button>
      </div>
    </Sheet>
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
