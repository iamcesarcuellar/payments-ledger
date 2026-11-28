import type { ReactNode } from 'react'

/** A short list of labelled values, as used on detail pages. */
export function DetailList({ items }: { items: { label: string; value: ReactNode }[] }) {
  return (
    <dl className="grid grid-cols-[minmax(6rem,auto)_minmax(0,1fr)] gap-x-6 gap-y-3 text-sm">
      {items.map((item) => (
        <div key={item.label} className="contents">
          <dt className="text-neutral-500">{item.label}</dt>
          <dd className="min-w-0 break-words text-neutral-900">{item.value}</dd>
        </div>
      ))}
    </dl>
  )
}
