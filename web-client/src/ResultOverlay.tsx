import { useEffect, useRef, type ReactNode } from 'react'

interface Props {
  eyebrow: string
  title: string
  children: ReactNode
}

/** Full-screen result at the end of a round or match. It stays until the phase changes. */
export default function ResultOverlay({ eyebrow, title, children }: Props) {
  const ref = useRef<HTMLDivElement | null>(null)
  useEffect(() => {
    ref.current?.focus()
  }, [])
  return (
    <div className="result-layer" role="dialog" aria-modal="true" aria-label={title}>
      <div className="result-panel" ref={ref} tabIndex={-1}>
        <div className="result-head">
          <p className="eyebrow">{eyebrow}</p>
          <h2 className="result-title">{title}</h2>
        </div>
        {children}
      </div>
    </div>
  )
}
