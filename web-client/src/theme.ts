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

export interface ThemeSwatch {
  id: string
  name: string
  hex: string
}

export const BACKGROUND_SWATCHES: ThemeSwatch[] = THEME_PRESETS.map((preset) => ({
  id: preset.id,
  name: preset.name,
  hex: preset.background,
}))

export const ACCENT_SWATCHES: ThemeSwatch[] = THEME_PRESETS.map((preset) => ({
  id: preset.id,
  name: preset.name,
  hex: preset.accent,
}))

/** R, G, B and A as whole numbers from 0 to 255. */
export interface RgbaColor {
  r: number
  g: number
  b: number
  a: number
}

const DEFAULT_THEME: ThemeState = {
  presetId: 'moss',
  background: THEME_PRESETS[0].background,
  accent: THEME_PRESETS[0].accent,
}

const THEME_KEY = 'roundtable.theme'
const HEX = /^#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/

type Rgb = [number, number, number]

function parseRgb(hex: string): Rgb {
  const n = parseInt(hex.slice(1, 7), 16)
  return [(n >> 16) & 255, (n >> 8) & 255, n & 255]
}

function parseAlpha(hex: string): number {
  return hex.length === 9 ? parseInt(hex.slice(7, 9), 16) / 255 : 1
}

function toHex(rgb: Rgb, alpha = 1): string {
  const base =
    '#' +
    rgb
      .map((value) => Math.max(0, Math.min(255, Math.round(value))).toString(16).padStart(2, '0'))
      .join('')
  if (alpha >= 1) return base
  const a = Math.max(0, Math.min(255, Math.round(alpha * 255)))
    .toString(16)
    .padStart(2, '0')
  return base + a
}

/** Mix two colors. t is the share of a, from 0 to 1. Alpha is ignored. */
function mix(a: string, b: string, t: number): string {
  const x = parseRgb(a)
  const y = parseRgb(b)
  return toHex([x[0] * t + y[0] * (1 - t), x[1] * t + y[1] * (1 - t), x[2] * t + y[2] * (1 - t)])
}

/** Put a see-through color over an opaque one. */
function over(color: string, backdrop: string): string {
  const alpha = parseAlpha(color)
  if (alpha >= 1) return color.slice(0, 7).toLowerCase()
  const fg = parseRgb(color)
  const bg = parseRgb(backdrop)
  return toHex([
    fg[0] * alpha + bg[0] * (1 - alpha),
    fg[1] * alpha + bg[1] * (1 - alpha),
    fg[2] * alpha + bg[2] * (1 - alpha),
  ])
}

/** A CSS color value: #rrggbb when opaque, rgba() when see-through. */
function cssColor(hex: string): string {
  const alpha = parseAlpha(hex)
  if (alpha >= 1) return hex.slice(0, 7).toLowerCase()
  const [r, g, b] = parseRgb(hex)
  return `rgba(${r}, ${g}, ${b}, ${Math.round(alpha * 1000) / 1000})`
}

function luminance(hex: string): number {
  const channels = parseRgb(hex).map((value) => {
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
  return typeof value === 'string' && HEX.test(value) ? value.toLowerCase() : fallback
}

export function isHexColor(value: string): boolean {
  return HEX.test(value)
}

/** Split a #rrggbb or #rrggbbaa color into R, G, B and A values from 0 to 255. */
export function hexToRgba(hex: string): RgbaColor {
  const safe = HEX.test(hex) ? hex : DEFAULT_THEME.background
  const [r, g, b] = parseRgb(safe)
  return { r, g, b, a: Math.round(parseAlpha(safe) * 255) }
}

/** Join R, G, B and A values into #rrggbb, or #rrggbbaa when not opaque. */
export function rgbaToHex(color: RgbaColor): string {
  const clamp = (value: number) => Math.max(0, Math.min(255, Math.round(value)))
  return toHex([clamp(color.r), clamp(color.g), clamp(color.b)], clamp(color.a) / 255)
}

/** The text or check color that stays readable on the given color. */
export function inkOn(hex: string): string {
  return readableOn(over(validHex(hex, DEFAULT_THEME.background), '#ffffff'))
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
    '--paper': cssColor(background),
    '--paper-backdrop': over(background, dark ? '#000000' : '#ffffff'),
    '--card': card,
    '--ink': ink,
    '--muted': muted,
    '--green': green,
    '--accent': cssColor(accent),
    '--accent-ink': readableOn(over(accent, card)),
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
