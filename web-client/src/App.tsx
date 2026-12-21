import { useEffect, useRef, useState } from 'react'
import {
  ConfirmDialog,
  InfoDrawer,
  PlayersDrawer,
  ScoresDrawer,
  ThemeDrawer,
  type ConfirmRequest,
  type DrawerKind,
  type HostControls,
  type InfoTabKind,
} from './Drawers'
import BrandMark from './BrandMark'
import LoveLetterGame from './LoveLetterGame'
import SecretNumberGame from './SecretNumberGame'
import WerewolfGame from './WerewolfGame'
import {
  HOST_ACTIONS,
  PROTOCOL_VERSION,
  type ClientMessage,
  type GameId,
  type GameInfo,
  type HostActionId,
  type LoveLetterView,
  type PlayerView,
  type ScoreboardView,
  type ServerMessage,
  type WerewolfView,
} from './protocol'
import { applyTheme, loadTheme, saveTheme, type ThemeState } from './theme'

type Status = 'idle' | 'connecting' | 'joined' | 'reconnecting'

const NAME_KEY = 'roundtable.guestName'
const LEGACY_TOKEN_KEY = 'roundtable.guestToken'
const PLAYER_ID_KEY = 'roundtable.playerId'
const ALERTS_KEY = 'roundtable.turnAlerts'
const EMPTY_SCOREBOARD: ScoreboardView = { entries: [] }
const STOP_RECONNECT_CODES = new Set([
  'ROOM_NOT_FOUND',
  'ROOM_FULL',
  'BAD_NAME',
  'UPDATE_REQUIRED',
  'FORBIDDEN_ORIGIN',
])

let fallbackPlayerId: string | null = null

function tokenKey(roomId: string): string {
  return `roundtable.guestToken.${roomId}`
}

function hostKeyKey(roomId: string): string {
  return `roundtable.hostKey.${roomId}`
}

// The connector phone opens its play room with #host=<key>. Keep the key in
// this tab only and remove it from the address bar so it is not shared.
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

function generatePlayerId(): string {
  const random = Math.random().toString(36).slice(2, 12) + Math.random().toString(36).slice(2, 8)
  return `p-${Date.now().toString(36)}-${random}`
}

/** A stable id for this browser, used to keep a player's score across renames and restarts. */
function loadPlayerId(): string {
  try {
    const saved = window.localStorage.getItem(PLAYER_ID_KEY)
    if (saved && saved.length >= 8) return saved
    const next = generatePlayerId()
    window.localStorage.setItem(PLAYER_ID_KEY, next)
    return next
  } catch {
    if (!fallbackPlayerId) fallbackPlayerId = generatePlayerId()
    return fallbackPlayerId
  }
}

function loadAlertsEnabled(): boolean {
  try {
    return window.localStorage.getItem(ALERTS_KEY) !== 'off'
  } catch {
    return true
  }
}

function saveAlertsEnabled(enabled: boolean) {
  try {
    window.localStorage.setItem(ALERTS_KEY, enabled ? 'on' : 'off')
  } catch {
    // Ignore.
  }
}

function vibrateTurn() {
  try {
    if (typeof navigator.vibrate === 'function') {
      navigator.vibrate([220, 100, 220])
    }
  } catch {
    // Vibration may be blocked by the browser. The on-screen prompt still shows.
  }
}

async function copyText(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
      return true
    }
  } catch {
    // Fall through to the legacy copy path.
  }
  try {
    const area = document.createElement('textarea')
    area.value = text
    area.setAttribute('readonly', '')
    area.style.position = 'fixed'
    area.style.opacity = '0'
    document.body.appendChild(area)
    area.select()
    let ok = false
    try {
      ok = document.execCommand('copy')
    } catch {
      ok = false
    }
    document.body.removeChild(area)
    return ok
  } catch {
    return false
  }
}

function loadRoomLink(roomId: string): string {
  return `${window.location.origin}/r/${roomId}`
}

function JoinQrCard({
  roomId,
  shareLabel,
  onShare,
}: {
  roomId: string
  shareLabel: string
  onShare: () => void
}) {
  const [copied, setCopied] = useState(false)
  const link = loadRoomLink(roomId)
  const hostName = window.location.hostname
  const localOnly =
    hostName === 'localhost' || hostName === '127.0.0.1' || hostName === '::1' || hostName === '[::1]'

  async function copyLink() {
    const ok = await copyText(link)
    if (ok) {
      setCopied(true)
      window.setTimeout(() => setCopied(false), 2000)
    }
  }

  return (
    <div className="join-card">
      <div className="stack">
        <h3>Invite players</h3>
        <p className="small">Guests scan this code on the same Wi-Fi, or open the link.</p>
      </div>
      <div className="join-qr">
        <img src={`/qr/${roomId}`} alt={`QR code to join room ${roomId}`} width={190} height={190} />
      </div>
      <p className="join-link">{link}</p>
      <div className="row">
        <button type="button" className="primary grow-btn" onClick={onShare}>
          {shareLabel || 'Share link'}
        </button>
        <button type="button" className="secondary grow-btn" onClick={copyLink}>
          {copied ? 'Copied' : 'Copy link'}
        </button>
      </div>
      {localOnly ? (
        <p className="notice">
          This page is open on localhost, so guests cannot use this link. Open the room from the
          connector phone link to get a Wi-Fi address.
        </p>
      ) : null}
    </div>
  )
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
  const [games, setGames] = useState<GameInfo[]>([])
  const [loveLetter, setLoveLetter] = useState<LoveLetterView | null>(null)
  const [werewolf, setWerewolf] = useState<WerewolfView | null>(null)
  const [scoreboard, setScoreboard] = useState<ScoreboardView>(EMPTY_SCOREBOARD)
  const [error, setError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)
  const [youAreHost, setYouAreHost] = useState(false)
  const [drawer, setDrawer] = useState<DrawerKind>(null)
  const [confirm, setConfirm] = useState<ConfirmRequest | null>(null)
  const [hostKey] = useState(() => loadHostKey(roomId))
  const [theme, setTheme] = useState<ThemeState>(loadTheme)
  const [alertsEnabled, setAlertsEnabled] = useState<boolean>(loadAlertsEnabled)
  const [shareLabel, setShareLabel] = useState('')
  const [menuOpen, setMenuOpen] = useState(false)
  const [infoTab, setInfoTab] = useState<InfoTabKind>('rules')

  const socketRef = useRef<WebSocket | null>(null)
  const heartbeatRef = useRef<number | null>(null)
  const reconnectTimerRef = useRef<number | null>(null)
  const nameRef = useRef<string>('')
  const tokenRef = useRef<string>(loadSavedToken(roomId))
  const hostKeyRef = useRef<string>(hostKey)
  const playerIdRef = useRef<string>(loadPlayerId())
  const shouldReconnectRef = useRef(false)
  const hasJoinedRef = useRef(false)
  const attemptRef = useRef(0)
  const previousTurnRef = useRef<string | null>(null)
  const shareLabelTimerRef = useRef<number | null>(null)

  useEffect(() => {
    applyTheme(theme)
    saveTheme(theme)
  }, [theme])

  useEffect(() => {
    return () => {
      if (shareLabelTimerRef.current !== null) window.clearTimeout(shareLabelTimerRef.current)
    }
  }, [])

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
    const socket = new WebSocket(
      `${scheme}://${window.location.host}/ws/${encodeURIComponent(roomId)}`,
    )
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
          playerId: playerIdRef.current,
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
        if (message.joined.playerId && message.joined.playerId.length >= 8) {
          playerIdRef.current = message.joined.playerId
          try {
            window.localStorage.setItem(PLAYER_ID_KEY, message.joined.playerId)
          } catch {
            // Ignore storage errors.
          }
        }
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
        setGames(message.view.games ?? [])
        setLoveLetter(message.view.loveLetter ?? null)
        setWerewolf(message.view.werewolf ?? null)
        setScoreboard(message.view.scoreboard ?? EMPTY_SCOREBOARD)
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
          setWerewolf(null)
          setScoreboard(EMPTY_SCOREBOARD)
          setGame('SECRET_NUMBER')
          setGames([])
          setYouAreHost(false)
          setDrawer(null)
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
          setWerewolf(null)
          setScoreboard(EMPTY_SCOREBOARD)
          setGame('SECRET_NUMBER')
          setGames([])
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
        setError('Could not reach the room. Check that you are on the same network as the connector phone.')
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
    setWerewolf(null)
    setScoreboard(EMPTY_SCOREBOARD)
    setGame('SECRET_NUMBER')
    setGames([])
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
    setWerewolf(null)
    setScoreboard(EMPTY_SCOREBOARD)
    setGame('SECRET_NUMBER')
    setGames([])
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

  function sendHostAction(
    action: HostActionId,
    actionGame?: GameId,
    wwDeck?: { roles: string[]; centerCount: number },
  ) {
    const socket = socketRef.current
    if (!socket || socket.readyState !== WebSocket.OPEN) return
    const message: ClientMessage = {
      v: PROTOCOL_VERSION,
      type: 'HOST_ACTION',
      hostAction: { action, game: actionGame, wwDeck },
    }
    socket.send(JSON.stringify(message))
  }

  function sendRename(newName: string) {
    const socket = socketRef.current
    if (!socket || socket.readyState !== WebSocket.OPEN) return
    const message: ClientMessage = { v: PROTOCOL_VERSION, type: 'RENAME', rename: { name: newName } }
    socket.send(JSON.stringify(message))
    setName(newName)
    nameRef.current = newName
    saveName(newName)
  }

  function sendWerewolfAction(message: ClientMessage) {
    const socket = socketRef.current
    if (!socket || socket.readyState !== WebSocket.OPEN) return
    setError(null)
    socket.send(JSON.stringify(message))
  }

  function submitGuess(value: number) {
    const socket = socketRef.current
    if (!socket || socket.readyState !== WebSocket.OPEN || !seatId) return
    if (!Number.isInteger(value) || value < 1 || value > 100) return
    if (guessedSeatIds.includes(seatId)) return
    const message: ClientMessage = {
      v: PROTOCOL_VERSION,
      type: 'GUESS',
      guess: { value },
    }
    socket.send(JSON.stringify(message))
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

  function askRename(newName: string) {
    setConfirm({
      title: `Change your name to ${newName}?`,
      message: 'Your seat, cards and score stay the same. Everyone in the room will see the new name at once.',
      confirmLabel: 'Change name',
      onConfirm: () => {
        setConfirm(null)
        sendRename(newName)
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

  function askRevealRound() {
    const missing = players.length - guessedSeatIds.length
    if (missing > 0) {
      setConfirm({
        title: 'Reveal now?',
        message: `${missing} ${missing === 1 ? 'player has' : 'players have'} not guessed yet. They cannot guess after the reveal.`,
        confirmLabel: 'Reveal',
        onConfirm: () => {
          setConfirm(null)
          sendHostAction(HOST_ACTIONS.REVEAL_ROUND)
        },
      })
    } else {
      sendHostAction(HOST_ACTIONS.REVEAL_ROUND)
    }
  }

  function gameName(id: GameId): string {
    return games.find((item) => item.id === id)?.name ?? id
  }

  function askSelectGame(nextGame: GameId) {
    const nextName = gameName(nextGame)
    const finishedLoveLetter = game === 'LOVE_LETTER' && loveLetter?.phase === 'MATCH_OVER'
    const finishedWerewolf = game === 'WEREWOLF' && werewolf?.phase === 'REVEALED'
    if (finishedLoveLetter || finishedWerewolf) {
      const oldName = gameName(game)
      setConfirm({
        title: `Switch to ${nextName}?`,
        message: `Switching clears the finished ${oldName} match, including tokens and the result. Scores stay.`,
        confirmLabel: 'Switch',
        onConfirm: () => {
          setConfirm(null)
          sendHostAction(HOST_ACTIONS.SELECT_GAME, nextGame)
        },
      })
    } else {
      sendHostAction(HOST_ACTIONS.SELECT_GAME, nextGame)
    }
  }

  function askNewLoveLetterMatch() {
    setConfirm({
      title: 'Start a new match?',
      message: 'This clears the current Love Letter match, including tokens and the winner. Scores stay.',
      confirmLabel: 'New match',
      onConfirm: () => {
        setConfirm(null)
        sendHostAction(HOST_ACTIONS.NEW_LL_MATCH)
      },
    })
  }

  function askFinishWerewolfVote() {
    const missing = (werewolf?.activeSeatIds.length ?? 0) - (werewolf?.votedSeatIds.length ?? 0)
    if (missing > 0) {
      setConfirm({
        title: 'Finish the vote now?',
        message: `${missing} ${missing === 1 ? 'player has' : 'players have'} not voted yet. They will count as abstaining.`,
        confirmLabel: 'Finish vote',
        onConfirm: () => {
          setConfirm(null)
          sendHostAction(HOST_ACTIONS.FINISH_WW_VOTE)
        },
      })
    } else {
      sendHostAction(HOST_ACTIONS.FINISH_WW_VOTE)
    }
  }

  function askNewWerewolfMatch() {
    setConfirm({
      title: 'Start a new match?',
      message: 'This clears the current Werewolf match, final cards and votes. Scores stay.',
      confirmLabel: 'New match',
      onConfirm: () => {
        setConfirm(null)
        sendHostAction(HOST_ACTIONS.NEW_WW_MATCH)
      },
    })
  }

  function askResetScores() {
    setConfirm({
      title: 'Reset the scoreboard?',
      message: 'Every win for every game in this room is cleared. This cannot be undone.',
      confirmLabel: 'Reset scores',
      onConfirm: () => {
        setConfirm(null)
        sendHostAction(HOST_ACTIONS.RESET_SCOREBOARD)
      },
    })
  }

  function toggleAlerts() {
    setAlertsEnabled((current) => {
      const next = !current
      saveAlertsEnabled(next)
      if (next) vibrateTurn()
      return next
    })
  }

  async function shareRoom() {
    const url = loadRoomLink(roomId)
    const title = `Roundtable room ${roomId}`
    const text = `Join Roundtable room ${roomId}`
    let label = 'Use copy instead'
    const nav = navigator as Navigator & {
      share?: (data: { title?: string; text?: string; url?: string }) => Promise<void>
    }
    if (typeof nav.share === 'function') {
      try {
        await nav.share({ title, text, url })
        label = 'Shared'
        setShareLabel(label)
        if (shareLabelTimerRef.current !== null) window.clearTimeout(shareLabelTimerRef.current)
        shareLabelTimerRef.current = window.setTimeout(() => setShareLabel(''), 2200)
        return
      } catch (shareError) {
        if (shareError instanceof DOMException && shareError.name === 'AbortError') return
      }
    }
    const copied = await copyText(url)
    label = copied ? 'Link copied' : 'Could not share'
    setShareLabel(label)
    if (shareLabelTimerRef.current !== null) window.clearTimeout(shareLabelTimerRef.current)
    shareLabelTimerRef.current = window.setTimeout(() => setShareLabel(''), 2200)
  }

  // Vibrate when it becomes my turn in Love Letter, or when Werewolf needs my action or vote.
  useEffect(() => {
    if (status !== 'joined' || !seatId) {
      previousTurnRef.current = null
      return
    }
    let turnKey: string | null = null
    if (game === 'LOVE_LETTER' && loveLetter) {
      if (
        loveLetter.phase === 'PLAYING' &&
        loveLetter.turnSeatId === seatId &&
        !loveLetter.eliminatedSeatIds.includes(seatId)
      ) {
        turnKey = `ll:${loveLetter.roundNumber}:${loveLetter.turnSeatId}`
      }
    } else if (game === 'WEREWOLF' && werewolf && werewolf.activeSeatIds.includes(seatId)) {
      if (werewolf.phase === 'NIGHT' && werewolf.pendingAction) {
        turnKey = `ww:${werewolf.roundNumber}:night:${werewolf.nightStep}`
      } else if (werewolf.phase === 'DISCUSSION') {
        turnKey = `ww:${werewolf.roundNumber}:discussion`
      } else if (werewolf.phase === 'VOTE' && !werewolf.myVoteTargetId) {
        turnKey = `ww:${werewolf.roundNumber}:vote:${werewolf.myVoteTargetId ?? 'none'}`
      }
    }
    if (turnKey && turnKey !== previousTurnRef.current && alertsEnabled) {
      vibrateTurn()
    }
    previousTurnRef.current = turnKey
  }, [status, seatId, game, loveLetter, werewolf, alertsEnabled])

  const kickDisabled =
    (game === 'SECRET_NUMBER' && roundState === 'GUESSING') ||
    (game === 'LOVE_LETTER' && loveLetter?.phase === 'PLAYING') ||
    (game === 'WEREWOLF' &&
      werewolf?.phase !== undefined &&
      werewolf.phase !== 'LOBBY' &&
      werewolf.phase !== 'REVEALED')

  const llPhase = loveLetter?.phase ?? 'LOBBY'
  const wwPhase = werewolf?.phase ?? 'LOBBY'
  const inLobby =
    game === 'SECRET_NUMBER'
      ? roundState === 'LOBBY'
      : game === 'LOVE_LETTER'
        ? llPhase === 'LOBBY'
        : wwPhase === 'LOBBY'

  const hostControls: HostControls | null =
    youAreHost && status === 'joined'
      ?         {
          game,
          games,
          roundState,
          loveLetter,
          werewolf,
          playerCount: players.length,
          guessedCount: guessedSeatIds.length,
          scoreCount: scoreboard.entries.length,
          onSelectGame: askSelectGame,
          onStartRound: () => sendHostAction(HOST_ACTIONS.START_ROUND),
          onReveal: askRevealRound,
          onNewRound: () => sendHostAction(HOST_ACTIONS.NEW_ROUND),
          onStartMatch: () => sendHostAction(HOST_ACTIONS.START_LL_MATCH),
          onNextRound: () => sendHostAction(HOST_ACTIONS.NEXT_LL_ROUND),
          onNewMatch: askNewLoveLetterMatch,
          onSetWwDeck: (roles, centerCount) =>
            sendHostAction(HOST_ACTIONS.SET_WW_DECK, undefined, { roles, centerCount }),
          onResetWwDeck: () => sendHostAction(HOST_ACTIONS.RESET_WW_DECK),
          onStartWwMatch: () => sendHostAction(HOST_ACTIONS.START_WW_MATCH),
          onStartWwVote: () => sendHostAction(HOST_ACTIONS.START_WW_VOTE),
          onFinishWwVote: askFinishWerewolfVote,
          onNewWwMatch: askNewWerewolfMatch,
          onResetScores: askResetScores,
        }
      : null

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
  const joined = status === 'joined'
  const playing = joined && !inLobby

  useEffect(() => {
    if (!menuOpen) return
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') setMenuOpen(false)
    }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [menuOpen])

  useEffect(() => {
    if (!joined) setMenuOpen(false)
  }, [joined])

  const navItems: { key: DrawerKind; label: string }[] = [
    { key: 'players', label: youAreHost ? 'Host' : 'Players' },
    { key: 'scores', label: 'Scores' },
    { key: 'info', label: 'Rules' },
    { key: 'theme', label: 'Theme' },
  ]

  function openDrawer(kind: DrawerKind) {
    setMenuOpen(false)
    if (kind === 'info') setInfoTab('rules')
    setDrawer(kind)
  }

  function openHowToPlay() {
    setMenuOpen(false)
    setInfoTab('how')
    setDrawer('info')
  }

  return (
    <>
      <a className="skip-link" href="#main-content">
        Skip to content
      </a>
      <main className={`shell${joined ? ' in-room' : ''}${playing ? ' in-play' : ''}`} id="main-content">
        {joined ? (
          <header className="topbar">
            <span className="brand">
              <BrandMark className="brand-mark" />
              <span className="eyebrow brand-name">Roundtable</span>
            </span>
            <nav className="top-nav" aria-label="Room menu">
              {navItems.map((item) => (
                <button
                  key={item.key}
                  type="button"
                  className="icon-btn"
                  onClick={() => openDrawer(item.key)}
                >
                  {item.label}
                </button>
              ))}
            </nav>
            <div className="nav-mobile">
              <button
                type="button"
                className="icon-btn nav-toggle"
                aria-label={menuOpen ? 'Close menu' : 'Open menu'}
                aria-expanded={menuOpen}
                aria-controls="room-menu"
                onClick={() => setMenuOpen((open) => !open)}
              >
                <svg
                  viewBox="0 0 24 24"
                  width="20"
                  height="20"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="2.4"
                  strokeLinecap="round"
                  aria-hidden="true"
                >
                  {menuOpen ? (
                    <path d="M5 5 L19 19 M19 5 L5 19" />
                  ) : (
                    <path d="M4 7 H20 M4 12 H20 M4 17 H20" />
                  )}
                </svg>
              </button>
              {menuOpen ? (
                <>
                  <button
                    type="button"
                    className="nav-backdrop"
                    aria-label="Close menu"
                    tabIndex={-1}
                    onClick={() => setMenuOpen(false)}
                  />
                  <div className="nav-menu" id="room-menu">
                    {navItems.map((item) => (
                      <button key={item.key} type="button" onClick={() => openDrawer(item.key)}>
                        {item.label}
                      </button>
                    ))}
                  </div>
                </>
              ) : null}
            </div>
          </header>
        ) : (
          <header className="head">
            <div className="row head-row">
              <span className="brand">
                <BrandMark className="brand-mark" />
                <span className="eyebrow">Roundtable · local party</span>
              </span>
              <div className="head-actions">
                <button type="button" className="icon-btn" onClick={() => setDrawer('theme')}>
                  Theme
                </button>
              </div>
            </div>
            <h1>Join the table.</h1>
          </header>
        )}

        <section className="card" aria-label={`Room ${roomId}`}>
          {!joined || inLobby ? (
            <div className="row">
              <h2>Room {roomId}</h2>
              <span className="chip">Local network</span>
            </div>
          ) : null}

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
              {inLobby ? (
                <p className="ok" role="status">
                  You are in as {myName ?? 'guest'}.
                  {youAreHost ? ' You are the host.' : ''}
                </p>
              ) : null}
              {inLobby ? (
                <JoinQrCard roomId={roomId} shareLabel={shareLabel} onShare={shareRoom} />
              ) : null}
              {game === 'LOVE_LETTER' && loveLetter ? (
                <LoveLetterGame
                  view={loveLetter}
                  seatId={seatId}
                  players={players}
                  onPlay={playLoveLetter}
                  youAreHost={youAreHost}
                  onHowToPlay={openHowToPlay}
                  onNextRound={() => sendHostAction(HOST_ACTIONS.NEXT_LL_ROUND)}
                  onNewMatch={askNewLoveLetterMatch}
                />
              ) : game === 'WEREWOLF' && werewolf ? (
                <WerewolfGame
                  view={werewolf}
                  seatId={seatId}
                  players={players}
                  youAreHost={youAreHost}
                  onHowToPlay={openHowToPlay}
                  onNewMatch={askNewWerewolfMatch}
                  onAction={(targets) =>
                    sendWerewolfAction({
                      v: PROTOCOL_VERSION,
                      type: 'WW_ACTION',
                      wwAction: { targets },
                    })
                  }
                  onVote={(targetSeatId) =>
                    sendWerewolfAction({ v: PROTOCOL_VERSION, type: 'WW_VOTE', wwVote: { targetSeatId } })
                  }
                />
              ) : game === 'WEREWOLF' ? (
                <section className="game">
                  <h3>Werewolf</h3>
                  <p className="small">Waiting for the room view.</p>
                </section>
              ) : (
                <SecretNumberGame
                  roundState={roundState}
                  seatId={seatId}
                  players={players}
                  guessedSeatIds={guessedSeatIds}
                  target={target}
                  guesses={guesses}
                  winnerSeatId={winnerSeatId}
                  youAreHost={youAreHost}
                  onGuess={submitGuess}
                  onHowToPlay={openHowToPlay}
                />
              )}
            </div>
          ) : null}

          {status === 'reconnecting' ? (
            <div className="joined">
              <p className="notice" role="status">
                Connection lost. Reconnecting automatically (try {attempt})…
              </p>
              <div className="row">
                <button type="button" className="primary grow-btn" onClick={reconnectNow}>
                  Reconnect now
                </button>
                <button type="button" className="secondary grow-btn" onClick={stopReconnecting}>
                  Stop
                </button>
              </div>
              <p className="small">Your name is saved. You can rename yourself after you reconnect.</p>
            </div>
          ) : null}

          {error ? (
            <p className="notice" role="alert">
              {error}
            </p>
          ) : null}
        </section>

        {!joined ? (
          <p className="hint">
            Keep this page open while the connector keeps the room open. Your name and seat are saved on
            this phone, so a reload or dropped connection rejoins on its own. Opening this link in a newer
            tab moves the seat to that tab.
          </p>
        ) : null}

        {drawer === 'players' ? (
          <PlayersDrawer
            players={players}
            seatId={seatId}
            myName={myName ?? name}
            canAct={status === 'joined'}
            youAreHost={youAreHost}
            kickDisabled={kickDisabled}
            kickDisabledReason="You cannot kick a player during a round or match."
            host={hostControls}
            alertsEnabled={alertsEnabled}
            shareLabel={shareLabel}
            onToggleAlerts={toggleAlerts}
            onShare={shareRoom}
            onRename={askRename}
            onKick={askKick}
            onLeave={askLeave}
            onClose={() => setDrawer(null)}
          />
        ) : null}

        {drawer === 'scores' ? (
          <ScoresDrawer
            games={games}
            scoreboard={scoreboard}
            currentGame={game}
            canReset={youAreHost && status === 'joined'}
            onResetScores={askResetScores}
            onClose={() => setDrawer(null)}
          />
        ) : null}

        {drawer === 'info' ? (
          <InfoDrawer
            game={game}
            roleCatalog={werewolf?.roleCatalog ?? []}
            cardCatalog={loveLetter?.cardCatalog ?? []}
            tab={infoTab}
            onTabChange={setInfoTab}
            onClose={() => setDrawer(null)}
          />
        ) : null}

        {drawer === 'theme' ? (
          <ThemeDrawer theme={theme} onChange={setTheme} onClose={() => setDrawer(null)} />
        ) : null}

        {confirm ? <ConfirmDialog request={confirm} onCancel={() => setConfirm(null)} /> : null}
      </main>
    </>
  )
}
