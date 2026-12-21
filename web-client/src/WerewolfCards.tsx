import type { WwRoleId } from './protocol'

/** Role cards for Werewolf: same paper card as Love Letter, with role art and a side seal. */

export const ROLE_COLORS: Record<string, string> = {
  WEREWOLF: '#a8323e',
  SEER: '#6a5aa0',
  ROBBER: '#c28a2e',
  TROUBLEMAKER: '#3f7f7a',
  INSOMNIAC: '#d0833a',
  DRUNK: '#b5533c',
  TANNER: '#7a6a55',
  VILLAGER: '#6f8f4e',
}

export const ROLE_TAGS: Record<string, string> = {
  WEREWOLF: 'Hide among the village',
  SEER: 'Look at cards',
  ROBBER: 'Steal a card',
  TROUBLEMAKER: 'Swap two players',
  INSOMNIAC: 'Check your card',
  DRUNK: 'Swap with the center',
  TANNER: 'Get voted out',
  VILLAGER: 'Find the wolves',
}

function RoleArt({ role, name }: { role: string; name: string }) {
  const common = {
    viewBox: '0 0 64 64',
    'aria-hidden': true,
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 3,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
  }
  const soft = { fill: 'var(--ca)', fillOpacity: 0.3 }
  const solid = { fill: 'var(--ca)' }
  switch (role) {
    case 'WEREWOLF':
      return (
        <svg {...common}>
          <path d="M13 9 L24 22 H40 L51 9 L53 34 C53 46 43 55 32 55 C21 55 11 46 11 34 Z" {...soft} />
          <circle cx="24" cy="34" r="3" {...solid} stroke="none" />
          <circle cx="40" cy="34" r="3" {...solid} stroke="none" />
          <path d="M28 45 H36 L32 50 Z" {...solid} />
        </svg>
      )
    case 'SEER':
      return (
        <svg {...common}>
          <circle cx="32" cy="26" r="18" {...soft} />
          <path d="M24 20 C26 16 30 14 34 15" />
          <path d="M18 54 H46 M23 45 L18 54 M41 45 L46 54" />
          <path d="M50 8 V16 M46 12 H54" />
        </svg>
      )
    case 'ROBBER':
      // A masked thief with a beanie: reads as "robber" at a glance.
      return (
        <svg {...common}>
          <path d="M15 24 C15 8 49 8 49 24 Z" {...soft} />
          <path d="M20 17 L22 24 M32 12 V24 M44 17 L42 24" />
          <path d="M9 30 C17 26 24 30 32 30 C40 30 47 26 55 30 C55 44 47 49 41 45 C37 42 35 40 32 40 C29 40 27 42 23 45 C17 49 9 44 9 30 Z" {...soft} />
          <ellipse cx="22" cy="35" rx="4.5" ry="3" fill="#fbf3df" />
          <ellipse cx="42" cy="35" rx="4.5" ry="3" fill="#fbf3df" />
          <path d="M26 54 H38" />
        </svg>
      )
    case 'TROUBLEMAKER':
      return (
        <svg {...common}>
          <path d="M10 24 H52 M43 15 L52 24 L43 33" />
          <path d="M54 42 H12 M21 33 L12 42 L21 51" />
          <circle cx="32" cy="32" r="4" {...solid} stroke="none" />
        </svg>
      )
    case 'INSOMNIAC':
      return (
        <svg {...common}>
          <path d="M26 28 H38 V52 H26 Z" {...soft} />
          <path d="M32 8 C40 17 40 24 32 27 C24 24 24 17 32 8 Z" {...solid} />
          <path d="M19 52 H45" />
        </svg>
      )
    case 'DRUNK':
      return (
        <svg {...common}>
          <path d="M14 20 H40 V50 H14 Z" {...soft} />
          <path d="M40 26 H47 C53 26 53 42 47 42 H40" />
          <path d="M14 20 C13 12 23 12 24 17 C26 11 36 12 36 17 C40 14 43 18 40 20" />
        </svg>
      )
    case 'TANNER':
      return (
        <svg {...common}>
          <path d="M17 54 V27 C17 11 47 11 47 27 V54 Z" {...soft} />
          <path d="M32 25 V41 M25 32 H39" />
          <path d="M10 54 H54" />
        </svg>
      )
    case 'VILLAGER':
      return (
        <svg {...common}>
          <path d="M9 33 L32 12 L55 33" />
          <path d="M15 29 V53 H49 V29" {...soft} />
          <path d="M27 53 V40 H37 V53" {...solid} stroke="none" />
        </svg>
      )
    default:
      // A role without its own art yet: a seal with its first letter.
      return (
        <svg {...common}>
          <circle cx="32" cy="32" r="22" {...soft} />
          <text x="32" y="42" textAnchor="middle" fontSize="28" fontWeight="700" fill="currentColor" stroke="none" fontFamily="Georgia, serif">
            {(name.trim()[0] ?? '?').toUpperCase()}
          </text>
        </svg>
      )
  }
}

function SideSeal({ side }: { side: string }) {
  const p = { viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 2.4, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const, 'aria-hidden': true }
  if (side === 'WEREWOLF')
    return (
      <svg {...p}>
        <path d="M17 4 A9 9 0 1 0 20 15 A7 7 0 0 1 17 4 Z" fill="currentColor" stroke="none" />
      </svg>
    )
  if (side === 'TANNER')
    return (
      <svg {...p}>
        <path d="M12 4 L14.2 9.6 L20 10 L15.6 13.8 L17 19.5 L12 16.4 L7 19.5 L8.4 13.8 L4 10 L9.8 9.6 Z" fill="currentColor" stroke="none" />
      </svg>
    )
  return (
    <svg {...p}>
      <path d="M4 12 L12 5 L20 12 M7 11 V19 H17 V11" />
    </svg>
  )
}

/** One role card. Size follows the width of the parent. */
export function RoleFace({ role, name, side }: { role: WwRoleId | string; name: string; side: string }) {
  return (
    <span
      className="tb-card"
      style={{
        ['--ca' as string]: ROLE_COLORS[role] ?? '#6d5642',
        // Long names shrink so they never push the side seal off the card.
        ['--nf' as string]: name.length >= 11 ? '8.6cqw' : name.length >= 9 ? '10cqw' : '12.5cqw',
      }}
    >
      <span className="tb-card-in">
        <span className="tb-card-top">
          <span className="tb-card-name">{name}</span>
          <span className="tb-card-val" role="img" aria-label={`${side.toLowerCase()} side`}>
            <SideSeal side={side} />
          </span>
        </span>
        <span className="tb-card-art">
          <RoleArt role={role} name={name} />
        </span>
        <span className="tb-card-tag">{ROLE_TAGS[role] ?? ''}</span>
      </span>
    </span>
  )
}
