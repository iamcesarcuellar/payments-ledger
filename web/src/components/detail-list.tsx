import type { ReactNode } from 'react'

/**
 * A short list of labelled values, as used on detail pages: side by side where there is room, and on a narrow screen
 * each label above its value, so that a long label never leaves its value no room.
 */
export function DetailList({ items }: { items: { label: string; value: ReactNode }[] }) {
  return (
    <dl className="grid grid-cols-1 gap-y-0.5 text-sm sm:grid-cols-[minmax(6rem,auto)_minmax(0,1fr)] sm:gap-x-6 sm:gap-y-3">
      {items.map((item) => (
        <div key={item.label} className="contents">
          <dt className="text-neutral-500">{item.label}</dt>
          <dd className="mb-2 min-w-0 break-words text-neutral-900 sm:mb-0">{item.value}</dd>
        </div>
      ))}
    </dl>
  )
}
