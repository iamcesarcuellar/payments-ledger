import { useId } from 'react'
import { DataTable } from '@/components/ui/data-table'

/** One bar: its label (the hour or the day), the text of its value, and its value as a plain number to draw it. */
export interface Bar {
  key: string
  label: string
  value: number
  text: string
}

/**
 * A bar chart drawn with the panel's own SVG (ADR 117), no chart library. The bars' heights are proportions for the
 * drawing only; every figure a person reads is the text the API's integers were formatted into. The drawing is hidden
 * from screen readers, which read the same figures as a table instead, and every bar says its label and value on hover.
 * A bar is never wider than a sixteenth of the chart, so that one period alone is drawn as a bar, not as a block.
 */
export function BarChart({
  title,
  bars,
  emptyText,
  figuresText,
}: {
  title: string
  bars: Bar[]
  emptyText: string
  figuresText: string
}) {
  const id = useId()
  const width = 640
  const height = 160
  const gap = bars.length > 40 ? 1 : 2
  const max = Math.max(1, ...bars.map((bar) => bar.value))
  const barWidth = bars.length === 0 ? 0 : Math.min(width / 16, Math.max(1, width / bars.length - gap))
  return (
    <figure className="flex min-w-0 flex-col gap-2">
      <figcaption id={`${id}-title`} className="text-sm font-medium text-neutral-900">
        {title}
      </figcaption>
      {bars.length === 0 ? (
        <p className="text-sm text-neutral-600">{emptyText}</p>
      ) : (
        <>
          <svg
            viewBox={`0 0 ${String(width)} ${String(height + 18)}`}
            className="h-auto w-full max-w-full"
            aria-hidden
            focusable="false"
          >
            <line x1="0" y1={height} x2={width} y2={height} className="stroke-neutral-300" strokeWidth="1" />
            {bars.map((bar, index) => {
              const barHeight = bar.value <= 0 ? 0 : Math.max(2, (bar.value / max) * (height - 8))
              const x = index * (barWidth + gap)
              return (
                <g key={bar.key}>
                  <rect
                    x={x}
                    y={height - barHeight}
                    width={barWidth}
                    height={barHeight}
                    rx="1"
                    className="fill-accent-600"
                  >
                    <title>{`${bar.label}: ${bar.text}`}</title>
                  </rect>
                  {(index === 0 || index === bars.length - 1) && (
                    <text
                      x={index === 0 ? x : x + barWidth}
                      y={height + 14}
                      textAnchor={index === 0 ? 'start' : 'end'}
                      className="fill-neutral-600 text-[11px]"
                    >
                      {bar.label}
                    </text>
                  )}
                </g>
              )
            })}
          </svg>
          <details className="text-sm">
            <summary className="cursor-pointer text-accent-700 hover:underline focus-visible:outline-2 focus-visible:outline-accent-600">
              {figuresText}
            </summary>
            <DataTable label={title} className="mt-2 max-h-64 overflow-y-auto">
              <tbody className="divide-y divide-neutral-100">
                {bars.map((bar) => (
                  <tr key={bar.key}>
                    <th scope="row" className="py-1 pr-4 font-normal text-neutral-700">
                      {bar.label}
                    </th>
                    <td className="py-1 text-right tabular-nums">{bar.text}</td>
                  </tr>
                ))}
              </tbody>
            </DataTable>
          </details>
        </>
      )}
    </figure>
  )
}
