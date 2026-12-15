export const PROTOCOL_VERSION = 1
export const MAX_SEATS = 20

export interface ClientMessage {
  v: number
  type: 'JOIN' | 'LEAVE' | 'HEARTBEAT'
  requestId?: string
  join?: {
    name: string
    roomId: string
  }
}

export interface PlayerView {
  seatId: string
  name: string
}

export interface ServerMessage {
  v: number
  type: 'JOINED' | 'VIEW' | 'ERROR'
  requestId?: string
  joined?: {
    seatId: string
    displayName: string
    roomId: string
  }
  view?: {
    roomId: string
    revision: number
    phase: string
    maxSeats: number
    players: PlayerView[]
  }
  error?: {
    code: string
    message: string
  }
}
