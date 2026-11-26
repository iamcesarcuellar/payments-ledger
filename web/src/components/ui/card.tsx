import type { HTMLAttributes } from 'react'
import { cn } from '@/lib/cn'

export function Card({ className, ...props }: HTMLAttributes<HTMLDivElement>) {
  return <div className={cn('rounded-lg border border-neutral-200 bg-white', className)} {...props} />
}

export function CardHeader({ title, description }: { title: string; description?: string }) {
  return (
    <div className="border-b border-neutral-200 px-6 py-4">
      <h2 className="text-base font-semibold text-neutral-900">{title}</h2>
      {description !== undefined && <p className="mt-1 text-sm text-neutral-600">{description}</p>}
    </div>
  )
}

export function CardBody({ className, ...props }: HTMLAttributes<HTMLDivElement>) {
  return <div className={cn('px-6 py-5', className)} {...props} />
}
