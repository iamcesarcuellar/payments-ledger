import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'

/** The one pagination of the panel: lists are read by cursor, a page more at a time, and say how many are shown. */
export function LoadMore({
  hasNextPage,
  isFetchingNextPage,
  fetchNextPage,
  shown,
}: {
  hasNextPage: boolean
  isFetchingNextPage: boolean
  fetchNextPage: () => unknown
  shown: number
}) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-wrap items-center gap-4">
      {hasNextPage && (
        <Button variant="secondary" disabled={isFetchingNextPage} onClick={() => void fetchNextPage()}>
          {isFetchingNextPage ? t('pagination.loading') : t('pagination.loadMore')}
        </Button>
      )}
      <span className="text-xs text-neutral-600" aria-live="polite">
        {t('pagination.shown', { count: shown })}
      </span>
    </div>
  )
}
