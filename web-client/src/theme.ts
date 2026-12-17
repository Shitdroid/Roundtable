export interface ThemeState {
  presetId: string | null
  background: string
  accent: string
}

export interface ThemePreset {
  id: string
  name: string
  background: string
  accent: string
}

export const THEME_PRESETS: ThemePreset[] = [
  { id: 'moss', name: 'Moss', background: '#f9f8f2', accent: '#225b49' },
  { id: 'sand', name: 'Sand', background: '#f6efe4', accent: '#8a5a32' },
  { id: 'sky', name: 'Sky', background: '#eef3f8', accent: '#2f5f8a' },
  { id: 'lavender', name: 'Lavender', background: '#f1eef8', accent: '#5b4a9a' },
  { id: 'dusk', name: 'Dusk', background: '#1c2321', accent: '#86c9a8' },
  { id: 'midnight', name: 'Midnight', background: '#1b2130', accent: '#8fb4ff' },
]

const DEFAULT_THEME: ThemeState = {
  presetId: 'moss',
  background: THEME_PRESETS[0].background,
  accent: THEME_PRESETS[0].accent,
}

const THEME_KEY = 'roundtable.theme'
const HEX = /^#[0-9a-fA-F]{6}$/

type Rgb = [number, number, number]

function parseHex(hex: string): Rgb {
  const n = parseInt(hex.slice(1), 16)
  return [(n >> 16) & 255, (n >> 8) & 255, n & 255]
}

function toHex(rgb: Rgb): string {
  return (
    '#' +
    rgb
      .map((value) => Math.max(0, Math.min(255, Math.round(value))).toString(16).padStart(2, '0'))
      .join('')
  )
}

/** Mix two colors. t is the share of a, from 0 to 1. */
function mix(a: string, b: string, t: number): string {
  const x = parseHex(a)
  const y = parseHex(b)
  return toHex([x[0] * t + y[0] * (1 - t), x[1] * t + y[1] * (1 - t), x[2] * t + y[2] * (1 - t)])
}

function luminance(hex: string): number {
  const channels = parseHex(hex).map((value) => {
    const s = value / 255
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4)
  })
  return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]
}

function contrast(a: string, b: string): number {
  const la = luminance(a)
  const lb = luminance(b)
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05)
}

function readableOn(background: string): string {
  return contrast('#ffffff', background) >= contrast('#172823', background) ? '#ffffff' : '#172823'
}

/** Move a color toward fallback until its contrast with background reaches 4.5. */
function readableText(color: string, background: string, fallback: string): string {
  let current = color
  for (let step = 1; step <= 10; step += 1) {
    if (contrast(current, background) >= 4.5) break
    current = mix(fallback, color, step / 10)
  }
  return current
}

function validHex(value: unknown, fallback: string): string {
  return typeof value === 'string' && HEX.test(value) ? value : fallback
}

export function loadTheme(): ThemeState {
  try {
    const raw = window.localStorage.getItem(THEME_KEY)
    if (!raw) return DEFAULT_THEME
    const parsed = JSON.parse(raw) as Partial<ThemeState>
    const presetId = typeof parsed.presetId === 'string' ? parsed.presetId : null
    return {
      presetId,
      background: validHex(parsed.background, DEFAULT_THEME.background),
      accent: validHex(parsed.accent, DEFAULT_THEME.accent),
    }
  } catch {
    return DEFAULT_THEME
  }
}

export function saveTheme(theme: ThemeState) {
  try {
    window.localStorage.setItem(THEME_KEY, JSON.stringify(theme))
  } catch {
    // Ignore storage errors; the theme still applies for this visit.
  }
}

/** Writes CSS variables that follow the chosen background and accent colors. */
export function applyTheme(theme: ThemeState) {
  const background = validHex(theme.background, DEFAULT_THEME.background)
  const accent = validHex(theme.accent, DEFAULT_THEME.accent)
  const dark = luminance(background) < 0.35
  const ink = dark ? '#eef2ee' : '#172823'
  const muted = mix(ink, background, dark ? 0.62 : 0.68)
  const card = dark ? mix('#ffffff', background, 0.07) : mix('#ffffff', background, 0.86)
  const line = dark ? mix('#ffffff', background, 0.18) : mix(ink, background, 0.14)
  const green = readableText(accent, background, ink)
  const mint = mix(accent, background, dark ? 0.24 : 0.17)
  const root = document.documentElement
  const vars: Record<string, string> = {
    '--paper': background,
    '--card': card,
    '--ink': ink,
    '--muted': muted,
    '--green': green,
    '--accent': accent,
    '--accent-ink': readableOn(accent),
    '--line': line,
    '--mint': mint,
    '--notice': dark ? mix('#f0b429', background, 0.22) : '#f9e8bd',
    '--notice-ink': dark ? '#ffe6b5' : '#574526',
    '--lav': dark ? mix('#a98bf0', background, 0.22) : '#e7def7',
    '--blue': dark ? mix('#7ea6ff', background, 0.2) : '#dce8ff',
    '--pink': dark ? mix('#ff9a7a', background, 0.2) : '#ffdecf',
    '--danger': dark ? '#ffb3a6' : '#9b2c1f',
    '--danger-bg': dark ? '#a33325' : '#9b2c1f',
  }
  for (const [name, value] of Object.entries(vars)) {
    root.style.setProperty(name, value)
  }
  root.style.colorScheme = dark ? 'dark' : 'light'
}
