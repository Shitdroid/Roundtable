/** Round table with four seats. The same mark is used by the app icon and favicon. */
export default function BrandMark({ className }: { className?: string }) {
  return (
    <svg className={className} viewBox="10 10 44 44" aria-hidden="true" focusable="false">
      <circle cx="32" cy="32" r="9" fill="currentColor" />
      <circle cx="32" cy="17.8" r="3.6" fill="currentColor" />
      <circle cx="46.2" cy="32" r="3.6" fill="currentColor" />
      <circle cx="32" cy="46.2" r="3.6" fill="currentColor" />
      <circle cx="17.8" cy="32" r="3.6" fill="currentColor" />
    </svg>
  )
}
