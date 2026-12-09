import { AlertTriangle, Inbox, Loader2, Lock, RotateCw } from 'lucide-react'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { problemMessage } from '@/lib/problems'

/**
 * The four states every screen that loads data shows, the same everywhere: loading, empty (with what can be done), an
 * error (the API's problem, translated by its type, with its status, the title of its type and a way to try again) and no
 * permission. Each says itself in words and with an icon: colour is never the only sign.
 */
export function LoadingState({ className }: { className?: string }) {
  const { t } = useTranslation()
  return (
    <p role="status" className={cn('flex items-center gap-2 text-sm text-neutral-600', className)}>
      <Loader2 className="size-4 shrink-0 animate-spin motion-reduce:animate-none" aria-hidden />
      {t('states.loading')}
    </p>
  )
}

export function EmptyState({ children, action }: { children: ReactNode; action?: ReactNode }) {
  return (
    <div
      role="status"
      className="flex flex-wrap items-start gap-3 rounded-md border border-dashed border-neutral-300 bg-white px-4 py-3 text-sm text-neutral-700"
    >
      <Inbox className="mt-0.5 size-4 shrink-0 text-neutral-500" aria-hidden />
      <div className="min-w-0 flex-1">{children}</div>
      {action !== undefined && <div className="shrink-0">{action}</div>}
    </div>
  )
}

/**
 * The refusals that are about what the caller may do: shown as a permission the role lacks. Any other 403 (a wrong
 * current password, an adjustment its own proposer tries to approve) is said in its own words.
 */
const PERMISSION_PROBLEMS = new Set(['permission-denied', 'person-required', 'access-denied', 'token-scope-not-held'])

/** A query or a mutation: a query can be tried again, a mutation is tried again by its own action. */
interface Failed {
  error: unknown
  refetch?: () => unknown
}

export function ErrorState({ of, error, onRetry }: { of?: Failed; error?: unknown; onRetry?: () => void }) {
  const { t } = useTranslation()
  const failure = of?.error ?? error
  const retry = onRetry ?? (of?.refetch === undefined ? undefined : () => void of.refetch?.())
  if (failure instanceof ApiError && failure.status === 403 && PERMISSION_PROBLEMS.has(failure.code)) {
    return <ForbiddenState error={failure} />
  }
  // The API answers in English, and its title is a value of its contract: the panel says the title of the problem's type in
  // the reader's language, and a type it does not know with the title as it arrived.
  const title =
    failure instanceof ApiError && typeof failure.problem.title === 'string'
      ? t(`problemTitles.${failure.code}`, { defaultValue: failure.problem.title })
      : undefined
  return (
    <div
      role="alert"
      className="flex flex-wrap items-start gap-3 rounded-md border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
    >
      <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden />
      <div className="min-w-0 flex-1">
        <p>{problemMessage(t, failure)}</p>
        {title !== undefined && (
          <p className="mt-1 text-xs break-words text-red-700">
            {t('states.problemTitle', { title, status: (failure as ApiError).status })}
          </p>
        )}
      </div>
      {retry !== undefined && (
        <Button variant="secondary" size="sm" onClick={retry}>
          <RotateCw className="size-4" aria-hidden />
          {t('states.retry')}
        </Button>
      )}
    </div>
  )
}

/** What the role may not see: said as such, never as an error of the product nor as a signed-out session. */
export function ForbiddenState({ error }: { error?: ApiError }) {
  const { t, i18n } = useTranslation()
  // The permission is named by its translated name; one the panel has no name for is not shown as its code.
  const code = typeof error?.problem.permission === 'string' ? error.problem.permission : undefined
  const permission =
    code !== undefined && i18n.exists(`permissionNames.${code}`) ? t(`permissionNames.${code}`) : undefined
  return (
    <div
      role="status"
      className="flex items-start gap-3 rounded-md border border-neutral-200 bg-neutral-50 px-4 py-3 text-sm text-neutral-700"
    >
      <Lock className="mt-0.5 size-4 shrink-0 text-neutral-500" aria-hidden />
      <div className="min-w-0">
        <p className="font-medium text-neutral-900">{t('states.forbiddenTitle')}</p>
        <p className="mt-0.5">
          {permission === undefined ? t('states.forbiddenBody') : t('states.forbiddenPermission', { permission })}
        </p>
      </div>
    </div>
  )
}

/**
 * A page that failed while it was being shown: said in the panel's own words, with a way to try again and a way back,
 * never the router's own screen with its stack.
 */
export function PageCrash() {
  const { t } = useTranslation()
  return (
    <main className="mx-auto flex max-w-xl flex-col gap-4 px-4 py-10">
      <div
        role="alert"
        className="flex items-start gap-3 rounded-md border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
      >
        <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden />
        <div className="min-w-0">
          <p className="font-medium">{t('states.crashTitle')}</p>
          <p className="mt-0.5">{t('states.crashBody')}</p>
        </div>
      </div>
      <div className="flex flex-wrap gap-3">
        <Button onClick={() => window.location.reload()}>{t('states.reload')}</Button>
        <a
          href="/"
          className="inline-flex items-center rounded-md px-3 py-2 text-sm font-medium text-accent-700 hover:underline"
        >
          {t('states.toDashboard')}
        </a>
      </div>
    </main>
  )
}
