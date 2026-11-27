import { useMemo } from 'react'
import { encode } from 'uqr'

/**
 * The image of a QR code's content, drawn in the browser: the ledger only hands out the content. One SVG path
 * of square modules, with a quiet border, sized by its container.
 */
export function QrImage({ content, label, className }: { content: string; label: string; className?: string }) {
  const { size, path } = useMemo(() => {
    const code = encode(content, { ecc: 'M', border: 2 })
    const squares: string[] = []
    code.data.forEach((row, y) =>
      row.forEach((dark, x) => {
        if (dark) squares.push(`M${x} ${y}h1v1h-1z`)
      }),
    )
    return { size: code.size, path: squares.join('') }
  }, [content])
  return (
    <svg
      role="img"
      aria-label={label}
      viewBox={`0 0 ${size} ${size}`}
      shapeRendering="crispEdges"
      className={className}
    >
      <rect width={size} height={size} fill="#ffffff" />
      <path d={path} fill="#111827" />
    </svg>
  )
}
