import { useEffect, type ReactNode } from 'react'
import { CARD_NAMES, CARD_TEXT } from './LoveLetterGame'
import { LL_MAX_PLAYERS, type GameId, type LoveLetterView, type PlayerView } from './protocol'
import { THEME_PRESETS, type ThemeState } from './theme'

export type DrawerKind = 'players' | 'info' | 'theme' | null

export interface ConfirmRequest {
  title: string
  message: string
  confirmLabel: string
  onConfirm: () => void
}

export interface HostControls {
  game: GameId
  roundState: string
  loveLetter: LoveLetterView | null
  playerCount: number
  guessedCount: number
  onSelectGame: (game: GameId) => void
  onStartRound: () => void
  onReveal: () => void
  onNewRound: () => void
  onStartMatch: () => void
  onNextRound: () => void
  onNewMatch: () => void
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
  useEscape(onClose)
  return (
    <div className="drawer-layer" role="dialog" aria-modal="true" aria-label={title}>
      <button type="button" className="drawer-backdrop" aria-label="Close" onClick={onClose} />
      <aside className="drawer">
        <div className="row">
          <h2>{title}</h2>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="Close">
            Close
          </button>
        </div>
        {children}
      </aside>
    </div>
  )
}

function HostControlsSection({ host }: { host: HostControls }) {
  const ll = host.loveLetter
  const llPhase = ll?.phase ?? 'LOBBY'
  const canSwitchGame =
    host.roundState === 'LOBBY' && (llPhase === 'LOBBY' || llPhase === 'MATCH_OVER')
  const inPlay =
    (host.game === 'SECRET_NUMBER' && host.roundState === 'GUESSING') ||
    (host.game === 'LOVE_LETTER' && llPhase === 'PLAYING')
  const roundWinnerNames = (ll?.roundWinnerSeatIds ?? []).map(
    (id) => ll?.seatNames?.[id] ?? 'Player',
  )
  const matchWinnerName = ll?.matchWinnerSeatId
    ? (ll?.seatNames?.[ll.matchWinnerSeatId] ?? 'Player')
    : null

  return (
    <section className="guide-section">
      <h3>Host controls</h3>
      <p className="small">
        {inPlay
          ? 'You cannot change the game or kick a player during a round.'
          : 'Start rounds and choose the game here. The phone only keeps the room open.'}
      </p>

      {canSwitchGame ? (
        <div className="stack">
          <p className="field">Game</p>
          <div className="row">
            <button
              type="button"
              className={
                host.game === 'SECRET_NUMBER'
                  ? 'secondary grow-btn game-btn active-option'
                  : 'secondary grow-btn game-btn'
              }
              disabled={host.game === 'SECRET_NUMBER'}
              onClick={() => host.onSelectGame('SECRET_NUMBER')}
            >
              Secret Number
            </button>
            <button
              type="button"
              className={
                host.game === 'LOVE_LETTER'
                  ? 'secondary grow-btn game-btn active-option'
                  : 'secondary grow-btn game-btn'
              }
              disabled={host.game === 'LOVE_LETTER'}
              onClick={() => host.onSelectGame('LOVE_LETTER')}
            >
              Love Letter
            </button>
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
      ) : (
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
      )}
    </section>
  )
}

interface PlayersDrawerProps {
  players: PlayerView[]
  seatId: string | null
  canAct: boolean
  canChangeName: boolean
  youAreHost: boolean
  kickDisabled: boolean
  kickDisabledReason: string
  host: HostControls | null
  onKick: (player: PlayerView) => void
  onChangeName: () => void
  onLeave: () => void
  onClose: () => void
}

export function PlayersDrawer({
  players,
  seatId,
  canAct,
  canChangeName,
  youAreHost,
  kickDisabled,
  kickDisabledReason,
  host,
  onKick,
  onChangeName,
  onLeave,
  onClose,
}: PlayersDrawerProps) {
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

      {canChangeName ? (
        <button type="button" className="secondary" onClick={onChangeName}>
          Use a different name
        </button>
      ) : null}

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

const CARD_ORDER = [1, 2, 3, 4, 5, 6, 7, 8]

export function InfoDrawer({ game, onClose }: { game: GameId; onClose: () => void }) {
  return (
    <DrawerFrame title="Rules and info" onClose={onClose}>
      <section className="guide-section">
        <h3>How this room works</h3>
        <ul className="guide-list">
          <li>No account and no internet are needed. Stay on the same Wi-Fi as the host.</li>
          <li>Your name and seat are saved on this phone. If the connection drops, the page rejoins on its own.</li>
          <li>Opening the room link in a newer tab moves your seat to that tab.</li>
          <li>
            In Love Letter every turn has a 60 second timer. If the player does not play in time, the
            server plays a random legal move for them. This keeps the game moving when someone is
            disconnected.
          </li>
          <li>The host can remove (kick) a player only when no round is in play.</li>
          <li>The host controls the room from the Host panel in this page. The host phone only keeps the room open.</li>
        </ul>
      </section>

      {game === 'LOVE_LETTER' ? (
        <>
          <section className="guide-section">
            <h3>Love Letter</h3>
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
              {CARD_ORDER.map((value) => (
                <li key={value}>
                  <strong>
                    {value} · {CARD_NAMES[value]}
                  </strong>
                  : {CARD_TEXT[value]}
                </li>
              ))}
            </ul>
          </section>
        </>
      ) : null}

      {game === 'SECRET_NUMBER' ? (
        <section className="guide-section">
          <h3>Secret Number</h3>
          <ul className="guide-list">
            <li>The host starts a round and picks a secret number from 1 to 100.</li>
            <li>Every player guesses one number. The number stays secret until the reveal.</li>
            <li>The host reveals the target. The closest guess wins the round.</li>
            <li>The host phone never sees the secret number until the reveal.</li>
          </ul>
        </section>
      ) : null}

      <section className="guide-section">
        <h3>More games</h3>
        <p className="small">
          New games will add their own rules here, such as roles and night order for Werewolf.
        </p>
      </section>
    </DrawerFrame>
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
  return (
    <DrawerFrame title="Theme" onClose={onClose}>
      <section className="guide-section">
        <h3>Presets</h3>
        <div className="theme-grid">
          {THEME_PRESETS.map((preset) => (
            <button
              key={preset.id}
              type="button"
              className={theme.presetId === preset.id ? 'theme-option selected' : 'theme-option'}
              onClick={() =>
                onChange({ presetId: preset.id, background: preset.background, accent: preset.accent })
              }
            >
              <span className="theme-swatch" style={{ background: preset.background }}>
                <span className="theme-swatch-dot" style={{ background: preset.accent }} />
              </span>
              <span>{preset.name}</span>
            </button>
          ))}
        </div>
      </section>

      <section className="guide-section">
        <h3>Custom colors</h3>
        <p className="small">
          Pick your own background and accent. Text color adjusts so it stays easy to read.
        </p>
        <div className="theme-custom">
          <label className="theme-color">
            <span className="field">Background</span>
            <input
              type="color"
              value={theme.background}
              onChange={(event) =>
                onChange({ ...theme, presetId: null, background: event.target.value })
              }
            />
          </label>
          <label className="theme-color">
            <span className="field">Accent</span>
            <input
              type="color"
              value={theme.accent}
              onChange={(event) =>
                onChange({ ...theme, presetId: null, accent: event.target.value })
              }
            />
          </label>
        </div>
        <button
          type="button"
          className="secondary"
          onClick={() =>
            onChange({
              presetId: THEME_PRESETS[0].id,
              background: THEME_PRESETS[0].background,
              accent: THEME_PRESETS[0].accent,
            })
          }
        >
          Reset to {THEME_PRESETS[0].name}
        </button>
      </section>
    </DrawerFrame>
  )
}

export function ConfirmDialog({ request, onCancel }: { request: ConfirmRequest; onCancel: () => void }) {
  useEscape(onCancel)
  return (
    <div className="drawer-layer dialog-layer" role="alertdialog" aria-modal="true" aria-label={request.title}>
      <button type="button" className="drawer-backdrop" aria-label="Cancel" onClick={onCancel} />
      <div className="dialog">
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
