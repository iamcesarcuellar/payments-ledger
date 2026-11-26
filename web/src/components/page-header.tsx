export function PageHeader({ title, description }: { title: string; description?: string }) {
  return (
    <header>
      <h1 className="text-2xl font-semibold tracking-tight text-neutral-900">{title}</h1>
      {description !== undefined && <p className="mt-1 text-sm text-neutral-600">{description}</p>}
    </header>
  )
}
