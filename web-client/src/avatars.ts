import type { IconName } from './Icons'

/** Avatar colors. The palette index is part of the avatar id, so keep the order. */
export const AVATAR_COLORS = ['#b5533c', '#3f7f7a', '#7a5a9a', '#c28a2e', '#3f5e8c', '#6f8f4e', '#c4687a', '#8a6a4a']

/** Emblem ids double as Icon names. The server only checks the shape of an id, so add emblems here. */
export const AVATAR_EMBLEMS = [
  'tree',
  'star',
  'bolt',
  'rocket',
  'coffee',
  'music',
  'flower',
  'heart',
  'boat',
  'rabbit',
  'moon',
  'sun',
  'leaf',
  'game',
  'cake',
  'key',
] as const satisfies readonly IconName[]

export type AvatarEmblem = (typeof AVATAR_EMBLEMS)[number]

export interface AvatarChoice {
  color: number
  emblem: AvatarEmblem
}

/** "c3-tree" is color 3 with the tree emblem. */
export function avatarId(choice: AvatarChoice): string {
  return `c${choice.color}-${choice.emblem}`
}

export function parseAvatar(id: string | null | undefined): AvatarChoice | null {
  const match = /^c([0-7])-([a-z]{2,12})$/.exec(id ?? '')
  if (!match) return null
  const emblem = AVATAR_EMBLEMS.find((item) => item === match[2])
  return emblem ? { color: Number(match[1]), emblem } : null
}

const AVATAR_KEY = 'roundtable.avatar'

/** The saved avatar, or a random one the first time, so nobody joins as a blank circle. */
export function loadAvatar(): string {
  try {
    const saved = window.localStorage.getItem(AVATAR_KEY)
    if (parseAvatar(saved)) return saved as string
  } catch {
    // Ignore.
  }
  const choice: AvatarChoice = {
    color: Math.floor(Math.random() * AVATAR_COLORS.length),
    emblem: AVATAR_EMBLEMS[Math.floor(Math.random() * AVATAR_EMBLEMS.length)],
  }
  const id = avatarId(choice)
  saveAvatar(id)
  return id
}

export function saveAvatar(id: string) {
  try {
    window.localStorage.setItem(AVATAR_KEY, id)
  } catch {
    // Ignore.
  }
}
