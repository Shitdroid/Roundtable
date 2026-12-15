import { useEffect, useRef, useState } from 'react'
import { MAX_SEATS, PROTOCOL_VERSION, type ClientMessage, type PlayerView, type ServerMessage } from './protocol'

type Status = 'idle' | 'connecting' | 'joined' | 'disconnected'

function roomIdFromPath(): string {
  const match = window.location.pathname.match(/^\/r\/([A-Za-z0-9]+)\/?$/)
  if (match) return match[1].toUpperCase()
  return 'LOBBY'
}

export default function App() {
  const roomId = roomIdFromPath()
  const [name, setName] = useState('')
  const [status, setStatus] = useState<Status>('idle')
  const [seatId, setSeatId] = useState<string | null>(null)
  const [players, setPlayers] = useState<PlayerView[]>([])
  const [error, setError] = useState<string | null>(null)
  const socketRef = useRef<WebSocket | null>(null)
  const heartbeatRef = useRef<number | null>(null)

  function clearHeartbeat() {
    if (heartbeatRef.current !== null) {
      window.clearInterval(heartbeatRef.current)
      heartbeatRef.current = null
    }
  }

  useEffect(() => {
    return () => {
      clearHeartbeat()
      socketRef.current?.close()
    }
  }, [])

  function join() {
    const trimmed = name.trim()
    if (!trimmed || status === 'connecting') return

    setError(null)
    setStatus('connecting')
    const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws'
    const socket = new WebSocket(`${scheme}://${window.location.host}/ws`)
    socketRef.current = socket
    let hasJoined = false

    socket.onopen = () => {
      const message: ClientMessage = {
        v: PROTOCOL_VERSION,
        type: 'JOIN',
        requestId: 'join-1',
        join: { name: trimmed, roomId },
      }
      socket.send(JSON.stringify(message))
      heartbeatRef.current = window.setInterval(() => {
        if (socket.readyState === WebSocket.OPEN) {
          const beat: ClientMessage = { v: PROTOCOL_VERSION, type: 'HEARTBEAT' }
          socket.send(JSON.stringify(beat))
        }
      }, 20000)
    }

    socket.onmessage = (event) => {
      let message: ServerMessage
      try {
        message = JSON.parse(String(event.data)) as ServerMessage
      } catch {
        return
      }
      if (message.type === 'JOINED' && message.joined) {
        hasJoined = true
        setSeatId(message.joined.seatId)
        setStatus('joined')
      } else if (message.type === 'VIEW' && message.view) {
        setPlayers(message.view.players)
      } else if (message.type === 'ERROR') {
        setError(message.error?.message ?? 'Something went wrong.')
        if (!hasJoined) {
          clearHeartbeat()
          socket.close()
          setStatus('idle')
        }
      }
    }

    socket.onerror = () => {
      if (!hasJoined) {
        setError('Could not reach the host. Check that you are on the same Wi-Fi.')
      }
    }

    socket.onclose = () => {
      clearHeartbeat()
      if (hasJoined) {
        setStatus('disconnected')
      } else {
        setStatus((previous) => (previous === 'connecting' ? 'idle' : previous))
      }
    }
  }

  const myName = players.find((player) => player.seatId === seatId)?.name

  return (
    <main className="shell">
      <header className="head">
        <span className="eyebrow">Roundtable · network spike</span>
        <h1>Join the table.</h1>
      </header>

      <section className="card">
        <div className="row">
          <h2>Room {roomId}</h2>
          <span className="chip">Local network</span>
        </div>

        {status !== 'joined' && status !== 'disconnected' ? (
          <form
            className="form"
            onSubmit={(event) => {
              event.preventDefault()
              join()
            }}
          >
            <label className="field" htmlFor="name">
              Your display name
            </label>
            <input
              id="name"
              value={name}
              maxLength={24}
              onChange={(event) => setName(event.target.value)}
              placeholder="e.g. Maya"
              autoComplete="off"
              autoCapitalize="words"
              disabled={status === 'connecting'}
            />
            <button type="submit" className="primary" disabled={!name.trim() || status === 'connecting'}>
              {status === 'connecting' ? 'Joining…' : 'Join room'}
            </button>
            <p className="small">No account needed. Everyone in this room can see your name.</p>
          </form>
        ) : null}

        {status === 'joined' ? (
          <div className="joined">
            <p className="ok">You are in as {myName ?? 'guest'}.</p>
            <h3>
              Players ({players.length} / {MAX_SEATS})
            </h3>
            <ul className="players">
              {players.map((player) => (
                <li key={player.seatId}>
                  <span className="avatar">{player.name.slice(0, 1).toUpperCase()}</span>
                  <span>
                    {player.name}
                    {player.seatId === seatId ? ' (you)' : ''}
                  </span>
                </li>
              ))}
            </ul>
          </div>
        ) : null}

        {status === 'disconnected' ? (
          <p className="notice">Connection lost. Check that the host phone still shows this room, then reload this page.</p>
        ) : null}
        {error ? (
          <p className="notice" role="alert">
            {error}
          </p>
        ) : null}
      </section>

      <p className="hint">Lobby test only. Games are not playable yet. Keep this page open while the host keeps the room open.</p>
    </main>
  )
}
