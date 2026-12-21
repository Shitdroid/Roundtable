/** Card faces for Love Letter: name top-left, value seal top-right, flat art, one-line effect at the bottom. */

export const CARD_COLORS: Record<number, string> = {
  1: '#b5533c',
  2: '#3f7f7a',
  3: '#c28a2e',
  4: '#c4687a',
  5: '#7a5a9a',
  6: '#3f5e8c',
  7: '#6f8f4e',
  8: '#a8323e',
}

export const CARD_TAGS: Record<number, string> = {
  1: 'Guess a hand',
  2: 'Peek at a hand',
  3: 'Compare hands',
  4: 'Safe until next turn',
  5: 'Force a discard',
  6: 'Swap hands',
  7: 'Hide behind royals',
  8: 'Never let go',
}

function CardArt({ value }: { value: number }) {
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
  switch (value) {
    case 1:
      return (
        <svg {...common}>
          <path d="M15 54 L43 11" />
          <path d="M44 6 L49 14 L40 14 Z" {...solid} stroke="none" />
          <path d="M24 20 H48 V34 C48 44 42 51 36 54 C30 51 24 44 24 34 Z" {...soft} />
          <path d="M31 35 L35 40 L42 31" />
        </svg>
      )
    case 2:
      return (
        <svg {...common}>
          <path d="M5 32 C15 17 49 17 59 32 C49 47 15 47 5 32 Z" {...soft} />
          <circle cx="32" cy="32" r="9" {...solid} stroke="none" />
          <circle cx="35" cy="29" r="2.8" fill="#f6ebd2" stroke="none" />
          <path d="M32 12 V7 M18 16 L15 12 M46 16 L49 12" />
        </svg>
      )
    case 3:
      return (
        <svg {...common}>
          <path d="M32 10 V52" />
          <path d="M14 18 H50" />
          <path d="M14 18 L6 36 H22 Z" {...soft} />
          <path d="M50 18 L42 36 H58 Z" {...soft} />
          <path d="M22 52 H42" />
        </svg>
      )
    case 4:
      return (
        <svg {...common}>
          <path d="M32 54 C20 45 8 34 8 21 C8 13 14 8 21 8 C26 8 30 11 32 15 C34 11 38 8 43 8 C50 8 56 13 56 21 C56 34 44 45 32 54 Z" {...soft} />
          <path d="M19 20 C20 16 24 14 28 15" />
        </svg>
      )
    case 5:
      return (
        <svg {...common}>
          <path d="M14 42 L12 22 L24 31 L32 18 L40 31 L52 22 L50 42 Z" {...soft} />
          <path d="M14 50 H50" />
          <circle cx="32" cy="10" r="3" {...solid} stroke="none" />
        </svg>
      )
    case 6:
      return (
        <svg {...common}>
          <path d="M12 44 L10 24 L23 34 L32 18 L41 34 L54 24 L52 44 Z" {...soft} />
          <path d="M32 18 V7 M27 11 H37" />
          <path d="M12 52 H52" />
        </svg>
      )
    case 7:
      return (
        <svg {...common}>
          <path d="M32 54 L10 26 C18 14 46 14 54 26 Z" {...soft} />
          <path d="M32 54 L10 26 M32 54 L54 26 M32 54 L21 18 M32 54 L32 14 M32 54 L43 18" />
          <circle cx="32" cy="55" r="3.2" {...solid} stroke="none" />
        </svg>
      )
    default:
      return (
        <svg {...common}>
          <path d="M16 14 H48 L59 30 L32 57 L5 30 Z" {...soft} />
          <path d="M5 30 H59" />
          <path d="M16 14 L24 30 L32 57 L40 30 L48 14" />
          <path d="M24 30 L32 14 L40 30" />
        </svg>
      )
  }
}

/** One card face. Its size follows the width of the parent, so set the width on a wrapper. */
export function CardFace({ value, name }: { value: number; name: string }) {
  return (
    <span className="tb-card" style={{ ['--ca' as string]: CARD_COLORS[value] ?? '#6d5642' }}>
      <span className="tb-card-in">
        <span className="tb-card-top">
          <span className="tb-card-name">{name}</span>
          <span className="tb-card-val" aria-hidden="true">
            {value}
          </span>
        </span>
        <span className="tb-card-art">
          <CardArt value={value} />
        </span>
        <span className="tb-card-tag">{CARD_TAGS[value] ?? ''}</span>
      </span>
    </span>
  )
}

export function CardBack() {
  return <span className="tb-back" aria-hidden="true" />
}
