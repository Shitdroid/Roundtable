export const PROTOCOL_VERSION = 6
export const MAX_SEATS = 20
export const LL_MAX_PLAYERS = 4
export const WW_MIN_PLAYERS = 3
export const WW_MAX_PLAYERS = 10
export const WW_MAX_CENTER = 3
export const WW_VOTE_SKIP = 'SKIP'

export const HOST_ACTIONS = {
  SELECT_GAME: 'SELECT_GAME',
  START_ROUND: 'START_ROUND',
  REVEAL_ROUND: 'REVEAL_ROUND',
  NEW_ROUND: 'NEW_ROUND',
  START_LL_MATCH: 'START_LL_MATCH',
  NEXT_LL_ROUND: 'NEXT_LL_ROUND',
  NEW_LL_MATCH: 'NEW_LL_MATCH',
  SET_WW_DECK: 'SET_WW_DECK',
  RESET_WW_DECK: 'RESET_WW_DECK',
  START_WW_MATCH: 'START_WW_MATCH',
  START_WW_VOTE: 'START_WW_VOTE',
  FINISH_WW_VOTE: 'FINISH_WW_VOTE',
  NEW_WW_MATCH: 'NEW_WW_MATCH',
  RESET_SCOREBOARD: 'RESET_SCOREBOARD',
} as const
export type HostActionId = (typeof HOST_ACTIONS)[keyof typeof HOST_ACTIONS]

export type GameId = 'SECRET_NUMBER' | 'LOVE_LETTER' | 'WEREWOLF'
export type WwRoleId =
  | 'WEREWOLF'
  | 'SEER'
  | 'ROBBER'
  | 'TROUBLEMAKER'
  | 'INSOMNIAC'
  | 'DRUNK'
  | 'TANNER'
  | 'VILLAGER'
export type WwSideId = 'VILLAGE' | 'WEREWOLF' | 'TANNER'
export type WwPhaseId = 'LOBBY' | 'NIGHT' | 'DISCUSSION' | 'VOTE' | 'REVEALED'
export type WwActionKindId =
  | 'INSPECT_ONE'
  | 'INSPECT_CENTER'
  | 'INSPECT_TWO_CENTER'
  | 'SWAP_SELF_OTHER'
  | 'SWAP_TWO_OTHERS'
  | 'SWAP_CENTER'
export type WwNoteKindId =
  | 'TEAMMATE'
  | 'SAW_ROLE'
  | 'YOUR_CARD'
  | 'LONE_WEREWOLF'
  | 'ROBBED'
  | 'SWAPPED_TWO'
  | 'SWAPPED_CENTER'

export type WwEventKindId =
  | 'DEALT'
  | 'WEREWOLVES'
  | 'LOOKED'
  | 'ROBBED'
  | 'SWAPPED_TWO'
  | 'SWAPPED_CENTER'
  | 'INSOMNIAC'
  | 'SKIPPED'

export type ClientMessageType =
  | 'JOIN'
  | 'LEAVE'
  | 'HEARTBEAT'
  | 'GUESS'
  | 'LL_PLAY'
  | 'KICK'
  | 'HOST_ACTION'
  | 'RENAME'
  | 'SET_AVATAR'
  | 'WW_ACTION'
  | 'WW_VOTE'
  | 'WW_CONTINUE'
export type ServerMessageType = 'JOINED' | 'VIEW' | 'ERROR'

export interface GameInfo {
  id: GameId
  name: string
}

export interface ClientMessage {
  v: number
  type: ClientMessageType
  requestId?: string
  join?: JoinPayload
  kick?: KickPayload
  guess?: GuessPayload
  playCard?: LlPlayPayload
  hostAction?: HostActionPayload
  rename?: RenamePayload
  avatar?: AvatarPayload
  wwAction?: WwActionPayload
  wwVote?: WwVotePayload
}

export interface JoinPayload {
  name: string
  roomId: string
  token?: string
  hostKey?: string
  playerId?: string
  avatar?: string
}

export interface KickPayload {
  seatId: string
}

export interface GuessPayload {
  value: number
}

export interface LlPlayPayload {
  cardValue: number
  targetSeatId?: string
  guess?: number
}

export interface WwDeckPayload {
  roles: string[]
  centerCount: number
}

export interface HostActionPayload {
  action: HostActionId
  game?: GameId
  wwDeck?: WwDeckPayload
}

export interface RenamePayload {
  name: string
}

/** An avatar id such as "c3-tree": palette color 3, tree emblem. */
export interface AvatarPayload {
  avatar: string
}

export interface WwActionPayload {
  targets: string[]
}

export interface WwVotePayload {
  targetSeatId?: string | null
}

export interface PlayerView {
  seatId: string
  name: string
  avatar?: string | null
}

export interface GuessView {
  seatId: string
  name: string
  value: number
}

export interface ScoreboardEntry {
  playerId: string
  name: string
  wins: Record<string, number>
}

export interface ScoreboardView {
  entries: ScoreboardEntry[]
}

export interface WwRoleInfo {
  id: WwRoleId
  name: string
  text: string
  side: WwSideId
  nightOrder: number
  actsAtNight: boolean
  maxCount: number
}

export interface WwRoleCard {
  seatId: string
  role: WwRoleId
}

export interface WwTarget {
  id: string
  label: string
}

export interface WwActionModeView {
  kind: WwActionKindId
  label: string
  prompt: string
  hint: string
  targets: WwTarget[]
  choose: number
  submitLabel: string
  invalidMessage: string
}

export interface WwActionView {
  modes: WwActionModeView[]
  allowSkip: boolean
  skipLabel: string
}

export interface WwNoteView {
  kind: WwNoteKindId
  seatId?: string | null
  label?: string | null
  role?: WwRoleId | null
  otherSeatId?: string | null
}

export interface WwTimelineEvent {
  kind: WwEventKindId
  seatId?: string | null
  role?: WwRoleId | null
  targets: WwTarget[]
  seen: WwRoleId[]
  cards: WwRoleCard[]
  center: WwRoleId[]
}

export interface WwVoteView {
  voterSeatId: string
  targetSeatId?: string | null
}

export interface WerewolfView {
  phase: WwPhaseId
  roundNumber: number
  activeSeatIds: string[]
  seatNames?: Record<string, string>
  roleCatalog: WwRoleInfo[]
  deckRoles: string[]
  centerCount: number
  nightStep?: WwRoleId | null
  role?: WwRoleId | null
  notes: WwNoteView[]
  review: WwNoteView[]
  waitingOn: string[]
  timeline: WwTimelineEvent[]
  pendingAction?: WwActionView | null
  votedSeatIds: string[]
  myVoteTargetId?: string | null
  votes: WwVoteView[]
  finalRoles: WwRoleCard[]
  finalCenterRoles: string[]
  winningSide?: WwSideId | null
  winnerSeatIds: string[]
  eliminatedSeatId?: string | null
  outcomeTitle?: string | null
  outcomeDetail?: string | null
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

export interface LlCardInfo {
  value: number
  name: string
  text: string
  needsTarget: boolean
  needsOpponent: boolean
  needsGuess: boolean
  forcedByHold: number[]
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
  cardCatalog: LlCardInfo[]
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

export interface ViewPayload {
  roomId: string
  revision: number
  phase: string
  maxSeats: number
  players: PlayerView[]
  roundState?: string
  games: GameInfo[]
  guessedSeatIds?: string[]
  target?: number | null
  guesses?: GuessView[]
  winnerSeatId?: string | null
  game?: GameId
  loveLetter?: LoveLetterView | null
  werewolf?: WerewolfView | null
  scoreboard?: ScoreboardView
  youAreHost?: boolean
}

export interface JoinedPayload {
  seatId: string
  displayName: string
  roomId: string
  token: string
  playerId: string
}

export interface ErrorPayload {
  code: string
  message: string
}

export interface ServerMessage {
  v: number
  type: ServerMessageType
  requestId?: string
  joined?: JoinedPayload
  view?: ViewPayload
  error?: ErrorPayload
}
