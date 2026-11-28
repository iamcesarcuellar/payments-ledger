import type { ReactNode } from 'react'
import { cn } from '@/lib/cn'

/**
 * The one table of the panel. A wide table scrolls inside its own box, never the page: the box is a named region that
 * takes the keyboard's focus, so it can be scrolled without a mouse. Header cells are `th` with their scope, as always.
 */
export function DataTable({ label, children, className }: { label: string; children: ReactNode; className?: string }) {
  return (
    <div
      role="region"
      aria-label={label}
      tabIndex={0}
      className={cn(
        'max-w-full overflow-x-auto focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent-600',
        className,
      )}
    >
      <table className="w-full text-left text-sm">{children}</table>
    </div>
  )
}
