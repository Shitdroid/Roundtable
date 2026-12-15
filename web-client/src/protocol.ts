export const PROTOCOL_VERSION = 1
export const MAX_SEATS = 20

export interface ClientMessage {
  v: number
  type: 'JOIN' | 'LEAVE' | 'HEARTBEAT' | 'GUESS'
  requestId?: string
  join?: {
    name: string
    roomId: string
    token?: string
  }
  guess?: {
    value: number
  }
}

export interface PlayerView {
  seatId: string
  name: string
}

export interface GuessView {
  seatId: string
  name: string
  value: number
}

export interface ServerMessage {
  v: number
  type: 'JOINED' | 'VIEW' | 'ERROR'
  requestId?: string
  joined?: {
    seatId: string
    displayName: string
    roomId: string
    token: string
  }
  view?: {
    roomId: string
    revision: number
    phase: string
    maxSeats: number
    players: PlayerView[]
    roundState?: string
    guessedSeatIds?: string[]
    target?: number | null
    guesses?: GuessView[]
    winnerSeatId?: string | null
  }
  error?: {
    code: string
    message: string
  }
}
