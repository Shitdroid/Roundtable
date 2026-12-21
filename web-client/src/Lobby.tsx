import { useState } from 'react'
import type { GameId, GameInfo, PlayerView } from './protocol'
import { Avatar } from './TableShell'

/** The room code as four paper tiles, like letters on a game box. */
export function RoomCode({ code }: { code: string }) {
  return (
    <div className="tb-code" role="img" aria-label={`Room code ${code.split('').join(' ')}`}>
      {code.split('').map((char, index) => (
        <span key={index} className="tb-code-tile" style={{ animationDelay: `${index * 70}ms` }}>
          {char}
        </span>
      ))}
    </div>
  )
}

const BLURBS: Record<GameId, { line: string; players: string }> = {
  SECRET_NUMBER: { line: 'Everyone guesses a hidden number from 1 to 100. Closest wins.', players: 'Any number of players' },
  LOVE_LETTER: { line: 'Hidden cards, quiet bluffs and one letter to deliver.', players: '2 to 4 players' },
  WEREWOLF: { line: 'One night, one vote. Find the wolves before they find you.', players: '3 to 10 players' },
}

interface Props {
  roomId: string
  game: GameId
  games: GameInfo[]
  players: PlayerView[]
  seatId: string | null
  youAreHost: boolean
  canSwitchGame: boolean
  canStart: boolean
  startLabel: string
  startHint: string
  shareLabel: string
  onSelectGame: (game: GameId) => void
  onStart: () => void
  onSetup?: () => void
  onShare: () => void
  onCopyLink: () => Promise<boolean>
  onHowToPlay: () => void
}

/** Before a game starts: the room code, an invitation, who is here, and one Start button. */
export default function Lobby({
  roomId,
  game,
  games,
  players,
  seatId,
  youAreHost,
  canSwitchGame,
  canStart,
  startLabel,
  startHint,
  shareLabel,
  onSelectGame,
  onStart,
  onSetup,
  onShare,
  onCopyLink,
  onHowToPlay,
}: Props) {
  const [copied, setCopied] = useState(false)
  const link = `${window.location.origin}/r/${roomId}`
  const host = window.location.hostname
  const localOnly = host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === '[::1]'
  const blurb = BLURBS[game]
  const gameName = games.find((item) => item.id === game)?.name ?? game

  async function copy() {
    if (await onCopyLink()) {
      setCopied(true)
      window.setTimeout(() => setCopied(false), 2000)
    }
  }

  return (
    <>
      <div className="tb-lobby">
        <section className="tb-lobby-hero">
          <p className="tb-eyebrow-lt">Room code</p>
          <RoomCode code={roomId} />
        </section>

        <section className="tb-paper tb-invite">
          <img src={`/qr/${roomId}`} alt={`QR code to join room ${roomId}`} width={132} height={132} />
          <div className="tb-invite-side">
            <h3>Invite players</h3>
            <p>Scan this on the same Wi-Fi, or send the link.</p>
            <p className="tb-link-text">{link}</p>
            <div className="tb-invite-actions">
              <button type="button" className="tb-gold-sm" onClick={onShare}>
                {shareLabel || 'Share link'}
              </button>
              <button type="button" className="tb-ghost-sm" onClick={copy}>
                {copied ? 'Copied' : 'Copy link'}
              </button>
            </div>
          </div>
        </section>
        {localOnly ? (
          <p className="tb-warn">
            This page is open on localhost, so guests cannot use this link. Open the room from the connector
            phone link to get a Wi-Fi address.
          </p>
        ) : null}

        <section className="tb-section">
          <h3 className="tb-section-title">
            At the table <span>{players.length}</span>
          </h3>
          <ul className="tb-seats">
            {players.map((player, index) => (
              <li key={player.seatId} className="tb-seat" style={{ animationDelay: `${Math.min(index, 8) * 60}ms` }}>
                <Avatar id={player.seatId} name={player.name} />
                <span className="tb-seat-name">{player.name}</span>
                {player.seatId === seatId ? <span className="tb-seat-you">you</span> : null}
              </li>
            ))}
          </ul>
        </section>

        <section className="tb-paper tb-game-card">
          <div>
            <p className="tb-eyebrow">Tonight’s game</p>
            <h3>{gameName}</h3>
            <p>{blurb.line}</p>
            <p className="tb-game-meta">{blurb.players}</p>
          </div>
          <button type="button" className="tb-ghost-sm" onClick={onHowToPlay}>
            How to play
          </button>
          {youAreHost && canSwitchGame && games.length > 1 ? (
            <div className="tb-game-switch" role="group" aria-label="Choose the game">
              {games.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={item.id === game ? 'tb-chip sel' : 'tb-chip'}
                  aria-pressed={item.id === game}
                  onClick={() => item.id !== game && onSelectGame(item.id)}
                >
                  {item.name}
                </button>
              ))}
            </div>
          ) : null}
        </section>
      </div>

      <section className="tb-dock tb-lobby-dock">
        {youAreHost ? (
          <>
            <button type="button" className="tb-primary" disabled={!canStart} onClick={onStart}>
              {startLabel}
            </button>
            {startHint ? <p className="tb-hint">{startHint}</p> : null}
            {onSetup ? (
              <button type="button" className="tb-link" onClick={onSetup}>
                Choose the cards
              </button>
            ) : null}
          </>
        ) : (
          <>
            <button type="button" className="tb-primary" disabled>
              Waiting for the host…
            </button>
            <p className="tb-hint">You are in. The game starts when the host is ready.</p>
          </>
        )}
      </section>
    </>
  )
}
