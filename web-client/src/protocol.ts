export const PROTOCOL_VERSION = 1
export const MAX_SEATS = 20
export const LL_MAX_PLAYERS = 4

export type GameId = 'SECRET_NUMBER' | 'LOVE_LETTER'

export interface ClientMessage {
  v: number
  type: 'JOIN' | 'LEAVE' | 'HEARTBEAT' | 'GUESS' | 'LL_PLAY' | 'KICK' | 'HOST_ACTION'
  requestId?: string
  join?: {
    name: string
    roomId: string
    token?: string
    hostKey?: string
  }
  kick?: {
    seatId: string
  }
  guess?: {
    value: number
  }
  playCard?: {
    cardValue: number
    targetSeatId?: string
    guess?: number
  }
  hostAction?: {
    action: string
    game?: GameId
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

export interface LlDiscardView {
  seatId: string
  cardValue: number
}

export interface LlRevealedCard {
  seatId: string
  cardValue: number
}

export interface LlPeekView {
  targetSeatId: string
  cardValue: number
}

export interface LlLastPlayView {
  actorSeatId: string
  cardValue: number
  targetSeatId?: string | null
  guessedValue?: number | null
  guardHit?: boolean | null
  revealed?: LlRevealedCard[]
  eliminatedSeatId?: string | null
  discardedCardValue?: number | null
  drewReplacement?: boolean | null
}

export interface LoveLetterView {
  phase: string
  roundNumber: number
  activeSeatIds: string[]
  seatNames?: Record<string, string>
  tokens: Record<string, number>
  tokenTarget: number
  turnSeatId?: string | null
  protectedSeatIds: string[]
  eliminatedSeatIds: string[]
  deckCount: number
  setAsideCards: number[]
  discardPile: LlDiscardView[]
  lastPlay?: LlLastPlayView | null
  hand: number[]
  peeks: LlPeekView[]
  roundWinnerSeatIds: string[]
  roundEndReason?: string | null
  revealedHands: LlRevealedCard[]
  matchWinnerSeatId?: string | null
  turnSecondsLeft?: number | null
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
    game?: GameId
    loveLetter?: LoveLetterView | null
    youAreHost?: boolean
  }
  error?: {
    code: string
    message: string
  }
}
