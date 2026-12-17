import { useEffect, useRef, useState } from 'react'
import {
  ConfirmDialog,
  InfoDrawer,
  PlayersDrawer,
  type ConfirmRequest,
  type DrawerKind,
} from './Drawers'
import LoveLetterGame from './LoveLetterGame'
import {
  PROTOCOL_VERSION,
  type ClientMessage,
  type GameId,
  type LoveLetterView,
  type PlayerView,
  type ServerMessage,
} from './protocol'

type Status = 'idle' | 'connecting' | 'joined' | 'reconnecting'

const NAME_KEY = 'roundtable.guestName'
const LEGACY_TOKEN_KEY = 'roundtable.guestToken'
const STOP_RECONNECT_CODES = new Set([
  'ROOM_NOT_FOUND',
  'ROOM_FULL',
  'BAD_NAME',
  'UPDATE_REQUIRED',
  'FORBIDDEN_ORIGIN',
])

function tokenKey(roomId: string): string {
  return `roundtable.guestToken.${roomId}`
}

function hostKeyKey(roomId: string): string {
  return `roundtable.hostKey.${roomId}`
}

// The host phone opens the room with #host=<key>. Keep the key in this tab only
// and remove it from the address bar so it is not shared by accident.
function loadHostKey(roomId: string): string {
  try {
    const params = new URLSearchParams(window.location.hash.slice(1))
    const fromHash = params.get('host') ?? ''
    if (fromHash) {
      window.sessionStorage.setItem(hostKeyKey(roomId), fromHash)
      window.history.replaceState(null, '', window.location.pathname + window.location.search)
      return fromHash
    }
    return window.sessionStorage.getItem(hostKeyKey(roomId)) ?? ''
  } catch {
    return ''
  }
}

function roomIdFromPath(): string {
  const match = window.location.pathname.match(/^\/r\/([A-Za-z0-9]+)\/?$/)
  if (match) return match[1].toUpperCase()
  return 'LOBBY'
}

function loadSavedName(): string {
  try {
    return window.localStorage.getItem(NAME_KEY) ?? ''
  } catch {
    return ''
  }
}

function loadSavedToken(roomId: string): string {
  try {
    return window.localStorage.getItem(tokenKey(roomId)) ??
      window.localStorage.getItem(LEGACY_TOKEN_KEY) ??
      ''
  } catch {
    return ''
  }
}

function saveToken(roomId: string, token: string) {
  try {
    window.localStorage.setItem(tokenKey(roomId), token)
    window.localStorage.removeItem(LEGACY_TOKEN_KEY)
  } catch {
    // Ignore storage errors.
  }
}

function clearToken(roomId: string) {
  try {
    window.localStorage.removeItem(tokenKey(roomId))
    window.localStorage.removeItem(LEGACY_TOKEN_KEY)
  } catch {
    // Ignore.
  }
}

function saveName(name: string) {
  try {
    window.localStorage.setItem(NAME_KEY, name)
  } catch {
    // Ignore storage errors; reconnect still works in-memory.
  }
}

export default function App() {
  const roomId = roomIdFromPath()
  const [name, setName] = useState(loadSavedName)
  const [status, setStatus] = useState<Status>(() => {
    const savedName = loadSavedName()
    const savedToken = loadSavedToken(roomId)
    return savedName && savedToken ? 'connecting' : 'idle'
  })
  const [seatId, setSeatId] = useState<string | null>(null)
  const [players, setPlayers] = useState<PlayerView[]>([])
  const [roundState, setRoundState] = useState<string>('LOBBY')
  const [guessedSeatIds, setGuessedSeatIds] = useState<string[]>([])
  const [target, setTarget] = useState<number | null>(null)
  const [guesses, setGuesses] = useState<{ seatId: string; name: string; value: number }[]>([])
  const [winnerSeatId, setWinnerSeatId] = useState<string | null>(null)
  const [game, setGame] = useState<GameId>('SECRET_NUMBER')
  const [loveLetter, setLoveLetter] = useState<LoveLetterView | null>(null)
  const [guessValue, setGuessValue] = useState<string>('')
  const [error, setError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)
  const [youAreHost, setYouAreHost] = useState(false)
  const [drawer, setDrawer] = useState<DrawerKind>(null)
  const [confirm, setConfirm] = useState<ConfirmRequest | null>(null)
  const [hostKey] = useState(() => loadHostKey(roomId))

  const socketRef = useRef<WebSocket | null>(null)
  const heartbeatRef = useRef<number | null>(null)
  const reconnectTimerRef = useRef<number | null>(null)
  const nameRef = useRef<string>('')
  const tokenRef = useRef<string>(loadSavedToken(roomId))
  const hostKeyRef = useRef<string>(hostKey)
  const shouldReconnectRef = useRef(false)
  const hasJoinedRef = useRef(false)
  const attemptRef = useRef(0)

  function clearHeartbeat() {
    if (heartbeatRef.current !== null) {
      window.clearInterval(heartbeatRef.current)
      heartbeatRef.current = null
    }
  }

  function clearReconnectTimer() {
    if (reconnectTimerRef.current !== null) {
      window.clearTimeout(reconnectTimerRef.current)
      reconnectTimerRef.current = null
    }
  }

  function closeSocket() {
    clearHeartbeat()
    const socket = socketRef.current
    socketRef.current = null
    if (socket && socket.readyState === WebSocket.OPEN) {
      socket.close()
    }
  }

  function scheduleReconnect() {
    if (!shouldReconnectRef.current || !nameRef.current) return
    clearReconnectTimer()
    const nextAttempt = attemptRef.current + 1
    attemptRef.current = nextAttempt
    setAttempt(nextAttempt)
    setStatus('reconnecting')
    const delay = Math.min(1000 * Math.pow(2, Math.min(nextAttempt - 1, 4)), 16000)
    reconnectTimerRef.current = window.setTimeout(() => {
      openSocket(nameRef.current)
    }, delay)
  }

  function openSocket(displayName: string) {
    closeSocket()
    setError(null)
    const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws'
    const socket = new WebSocket(`${scheme}://${window.location.host}/ws`)
    socketRef.current = socket
    hasJoinedRef.current = false

    socket.onopen = () => {
      if (socketRef.current !== socket) return
      const message: ClientMessage = {
        v: PROTOCOL_VERSION,
        type: 'JOIN',
        requestId: 'join-1',
        join: {
          name: displayName,
          roomId,
          token: tokenRef.current || undefined,
          hostKey: hostKeyRef.current || undefined,
        },
      }
      socket.send(JSON.stringify(message))
      heartbeatRef.current = window.setInterval(() => {
        if (socket.readyState === WebSocket.OPEN) {
          const beat: ClientMessage = { v: PROTOCOL_VERSION, type: 'HEARTBEAT' }
          socket.send(JSON.stringify(beat))
        }
      }, 15000)
    }

    socket.onmessage = (event) => {
      if (socketRef.current !== socket) return
      let message: ServerMessage
      try {
        message = JSON.parse(String(event.data)) as ServerMessage
      } catch {
        return
      }
      if (message.type === 'JOINED' && message.joined) {
        hasJoinedRef.current = true
        setSeatId(message.joined.seatId)
        tokenRef.current = message.joined.token
        saveToken(roomId, message.joined.token)
        setStatus('joined')
        attemptRef.current = 0
        setAttempt(0)
      } else if (message.type === 'VIEW' && message.view) {
        setPlayers(message.view.players)
        setRoundState(message.view.roundState ?? 'LOBBY')
        setGuessedSeatIds(message.view.guessedSeatIds ?? [])
        setTarget(message.view.target ?? null)
        setGuesses(message.view.guesses ?? [])
        setWinnerSeatId(message.view.winnerSeatId ?? null)
        setGame(message.view.game ?? 'SECRET_NUMBER')
        setLoveLetter(message.view.loveLetter ?? null)
        setYouAreHost(message.view.youAreHost ?? false)
      } else if (message.type === 'ERROR') {
        const code = message.error?.code ?? ''
        const text = message.error?.message ?? 'Something went wrong.'
        setError(text)
        if (code === 'SEAT_REPLACED') {
          shouldReconnectRef.current = false
          clearReconnectTimer()
          closeSocket()
          setSeatId(null)
          setPlayers([])
          setLoveLetter(null)
          setGame('SECRET_NUMBER')
          setYouAreHost(false)
          setStatus('idle')
        } else if (code === 'KICKED') {
          shouldReconnectRef.current = false
          clearReconnectTimer()
          closeSocket()
          clearToken(roomId)
          tokenRef.current = ''
          setSeatId(null)
          setPlayers([])
          setGuessedSeatIds([])
          setTarget(null)
          setGuesses([])
          setWinnerSeatId(null)
          setLoveLetter(null)
          setGame('SECRET_NUMBER')
          setYouAreHost(false)
          setDrawer(null)
          setStatus('idle')
        } else if (!hasJoinedRef.current) {
          if (STOP_RECONNECT_CODES.has(code)) {
            shouldReconnectRef.current = false
            clearReconnectTimer()
            closeSocket()
            setStatus('idle')
          } else {
            closeSocket()
            if (shouldReconnectRef.current) {
              scheduleReconnect()
            } else {
              setStatus('idle')
            }
          }
        }
      }
    }

    socket.onerror = () => {
      if (socketRef.current !== socket) return
      if (!hasJoinedRef.current) {
        setError('Could not reach the host. Check that you are on the same network as the host.')
      }
    }

    socket.onclose = () => {
      if (socketRef.current !== socket) return
      socketRef.current = null
      clearHeartbeat()
      if (hasJoinedRef.current) {
        hasJoinedRef.current = false
        setSeatId(null)
        if (shouldReconnectRef.current) {
          scheduleReconnect()
        } else {
          setStatus('idle')
        }
      } else {
        if (shouldReconnectRef.current && nameRef.current) {
          scheduleReconnect()
        } else {
          setStatus((previous) => (previous === 'connecting' ? 'idle' : previous))
        }
      }
    }
  }

  function join() {
    const trimmed = name.trim()
    if (!trimmed || status === 'connecting') return

    nameRef.current = trimmed
    shouldReconnectRef.current = true
    saveName(trimmed)
    setError(null)
    setStatus('connecting')
    attemptRef.current = 0
    setAttempt(0)
    openSocket(trimmed)
  }

  function reconnectNow() {
    if (!nameRef.current) return
    clearReconnectTimer()
    setError(null)
    setStatus('connecting')
    openSocket(nameRef.current)
  }

  function stopReconnecting() {
    shouldReconnectRef.current = false
    clearReconnectTimer()
    closeSocket()
    setStatus('idle')
    setSeatId(null)
    setPlayers([])
    setLoveLetter(null)
    setGame('SECRET_NUMBER')
    setYouAreHost(false)
  }

  /** Leaves the seat for good: tells the server, drops the reconnect token, keeps the name. */
  function leaveRoom() {
    shouldReconnectRef.current = false
    clearReconnectTimer()
    const socket = socketRef.current
    if (socket && socket.readyState === WebSocket.OPEN) {
      const message: ClientMessage = { v: PROTOCOL_VERSION, type: 'LEAVE' }
      socket.send(JSON.stringify(message))
    }
    closeSocket()
    clearToken(roomId)
    tokenRef.current = ''
    setStatus('idle')
    setSeatId(null)
    setPlayers([])
    setGuessedSeatIds([])
    setTarget(null)
    setGuesses([])
    setWinnerSeatId(null)
    setLoveLetter(null)
    setGame('SECRET_NUMBER')
    setYouAreHost(false)
    setError(null)
    setDrawer(null)
  }

  function kickPlayer(targetSeatId: string) {
    const socket = socketRef.current
    if (!socket || socket.readyState !== WebSocket.OPEN) return
    const message: ClientMessage = { v: PROTOCOL_VERSION, type: 'KICK', kick: { seatId: targetSeatId } }
    socket.send(JSON.stringify(message))
  }

  function submitGuess() {
    const socket = socketRef.current
    const value = Number(guessValue)
    if (!socket || socket.readyState !== WebSocket.OPEN || !seatId) return
    if (!Number.isInteger(value) || value < 1 || value > 100) return
    if (guessedSeatIds.includes(seatId)) return
    const message: ClientMessage = {
      v: PROTOCOL_VERSION,
      type: 'GUESS',
      guess: { value },
    }
    socket.send(JSON.stringify(message))
    setGuessValue('')
  }

  function playLoveLetter(cardValue: number, targetSeatId?: string, guess?: number) {
    const socket = socketRef.current
    if (!socket || socket.readyState !== WebSocket.OPEN || !seatId) return
    setError(null)
    const message: ClientMessage = {
      v: PROTOCOL_VERSION,
      type: 'LL_PLAY',
      playCard: { cardValue, targetSeatId, guess },
    }
    socket.send(JSON.stringify(message))
  }

  function changeName() {
    leaveRoom()
    try {
      window.localStorage.removeItem(NAME_KEY)
    } catch {
      // Ignore.
    }
    setName('')
    nameRef.current = ''
  }

  function askChangeName() {
    setConfirm({
      title: 'Use a different name?',
      message: 'You will leave this room and lose your seat. You can join again with a new name.',
      confirmLabel: 'Leave and change name',
      onConfirm: () => {
        setConfirm(null)
        changeName()
      },
    })
  }

  function askLeave() {
    setConfirm({
      title: 'Leave room?',
      message: 'You will lose your seat in this room. To rejoin, enter your name again.',
      confirmLabel: 'Leave room',
      onConfirm: () => {
        setConfirm(null)
        leaveRoom()
      },
    })
  }

  function askKick(player: PlayerView) {
    setConfirm({
      title: `Kick ${player.name}?`,
      message: 'They are removed from the room and lose their seat. They can join again with the room link.',
      confirmLabel: 'Kick',
      onConfirm: () => {
        setConfirm(null)
        kickPlayer(player.seatId)
      },
    })
  }

  const kickDisabled =
    (game === 'SECRET_NUMBER' && roundState === 'GUESSING') ||
    (game === 'LOVE_LETTER' && loveLetter?.phase === 'PLAYING')

  useEffect(() => {
    const savedName = loadSavedName()
    const savedToken = loadSavedToken(roomId)
    if (savedName) {
      setName(savedName)
      nameRef.current = savedName
    }
    tokenRef.current = savedToken
    if (savedName && savedToken) {
      shouldReconnectRef.current = true
      setStatus('connecting')
      openSocket(savedName)
    }
    return () => {
      shouldReconnectRef.current = false
      clearReconnectTimer()
      closeSocket()
    }
  }, [])

  useEffect(() => {
    function onVisibility() {
      if (document.visibilityState !== 'visible') return
      if (shouldReconnectRef.current && nameRef.current && status !== 'joined' && status !== 'connecting') {
        reconnectNow()
      }
    }
    function onOnline() {
      if (shouldReconnectRef.current && nameRef.current && status !== 'joined') {
        reconnectNow()
      }
    }
    document.addEventListener('visibilitychange', onVisibility)
    window.addEventListener('online', onOnline)
    return () => {
      document.removeEventListener('visibilitychange', onVisibility)
      window.removeEventListener('online', onOnline)
    }
  }, [status])

  const myName = players.find((player) => player.seatId === seatId)?.name

  return (
    <main className="shell">
      <header className="head">
        <div className="row">
          <span className="eyebrow">Roundtable · local party</span>
          {status !== 'idle' ? (
            <div className="head-actions">
              <button type="button" className="icon-btn" onClick={() => setDrawer('players')}>
                Players
              </button>
              <button type="button" className="icon-btn" onClick={() => setDrawer('info')}>
                Rules
              </button>
            </div>
          ) : null}
        </div>
        <h1>Join the table.</h1>
      </header>

      <section className="card">
        <div className="row">
          <h2>Room {roomId}</h2>
          <span className="chip">Local network</span>
        </div>

        {status === 'idle' || status === 'connecting' ? (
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
            <p className="ok">
              You are in as {myName ?? 'guest'}.
              {youAreHost ? ' You are the host.' : ''}
            </p>
            {game === 'LOVE_LETTER' && loveLetter ? (
              <LoveLetterGame view={loveLetter} seatId={seatId} players={players} onPlay={playLoveLetter} />
            ) : (
              <section className="game">
                <h3>Secret Number</h3>
                {roundState === 'LOBBY' ? (
                  <p className="small">Waiting for the host to start a round.</p>
                ) : null}
                {roundState === 'GUESSING' ? (
                  <div>
                    <p className="small">
                      Guess a number from 1 to 100. {guessedSeatIds.length} of {players.length} guessed.
                    </p>
                    {seatId && !guessedSeatIds.includes(seatId) ? (
                      <div className="row">
                        <input
                          type="number"
                          min={1}
                          max={100}
                          value={guessValue}
                          onChange={(event) => setGuessValue(event.target.value)}
                          placeholder="Your guess"
                        />
                        <button type="button" className="primary" onClick={submitGuess}>
                          Guess
                        </button>
                      </div>
                    ) : (
                      <p className="ok">Your guess is in. Waiting for the reveal.</p>
                    )}
                  </div>
                ) : null}
                {roundState === 'REVEALED' ? (
                  <div>
                    <p className="ok">Target: {target}</p>
                    <ul className="players">
                      {guesses.map((guess) => (
                        <li key={guess.seatId}>
                          <span className="avatar">{guess.name.slice(0, 1).toUpperCase()}</span>
                          <span>
                            {guess.name}: {guess.value}
                            {guess.seatId === winnerSeatId ? ' (closest)' : ''}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>
                ) : null}
              </section>
            )}
            <button type="button" className="primary" onClick={askChangeName}>
              Use a different name
            </button>
          </div>
        ) : null}

        {status === 'reconnecting' ? (
          <div className="joined">
            <p className="notice">
              Connection lost. Reconnecting automatically (try {attempt})…
            </p>
            <div className="row">
              <button type="button" className="primary" onClick={reconnectNow}>
                Reconnect now
              </button>
              <button type="button" className="primary" onClick={stopReconnecting}>
                Stop
              </button>
            </div>
            <button type="button" className="primary" onClick={askChangeName}>
              Use a different name
            </button>
          </div>
        ) : null}

        {error ? (
          <p className="notice" role="alert">
            {error}
          </p>
        ) : null}
      </section>

      <p className="hint">
        Keep this page open while the host keeps the room open. Your name and seat are saved on this phone, so a reload or dropped connection rejoins on its own. Opening this link in a newer tab moves the seat to that tab.
      </p>

      {drawer === 'players' ? (
        <PlayersDrawer
          players={players}
          seatId={seatId}
          canAct={status === 'joined'}
          youAreHost={youAreHost && status === 'joined'}
          kickDisabled={kickDisabled}
          kickDisabledReason="You cannot kick a player during a round."
          onKick={askKick}
          onLeave={askLeave}
          onClose={() => setDrawer(null)}
        />
      ) : null}

      {drawer === 'info' ? <InfoDrawer game={game} onClose={() => setDrawer(null)} /> : null}

      {confirm ? <ConfirmDialog request={confirm} onCancel={() => setConfirm(null)} /> : null}
    </main>
  )
}
