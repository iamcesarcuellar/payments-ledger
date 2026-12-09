import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { DateTime } from '@/components/date-time'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { BalanceChecks, TAccountGrid } from '@/components/t-account'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { useTrail } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import type { Organization } from '@/lib/types'

/**
 * The trail of an operation (ADR 118): its entries in the order they were recorded, each in T accounts with its seal, and
 * at the end the net effect of them all on every account they touch. {@code origins} are the operation and what belongs
 * to it, as type:identifier (a payment, its return and the holds of its return and its refunds, for instance).
 */
export function OperationTrail({ organization, origins }: { organization: Organization; origins: string[] }) {
  const { t } = useTranslation()
  const canView = organization.permissions.includes('entries.view')
  const trail = useTrail(organization.id, origins, canView)
  if (!canView) {
    return null
  }
  return (
    <Card>
      <CardHeader title={t('trail.title')} description={t('trail.hint')} />
      <CardBody className="flex flex-col gap-6">
        {trail.isPending && <LoadingState />}
        {trail.isError && <ErrorState of={trail} />}
        {trail.isSuccess && trail.data.entries.length === 0 && <EmptyState>{t('trail.empty')}</EmptyState>}
        {trail.isSuccess && trail.data.entries.length > 0 && (
          <>
            <ol className="flex flex-col gap-6">
              {trail.data.entries.map((entry, index) => (
                <li key={entry.id} className="flex flex-col gap-3">
                  <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm">
                    <span className="font-medium text-neutral-500 tabular-nums">
                      {t('trail.step', { number: index + 1 })}
                    </span>
                    <Link
                      to={`/entries/${entry.id}`}
                      className="font-medium break-words text-accent-700 hover:underline"
                    >
                      {systemText(t, entry.description)}
                    </Link>
                    <EntryKindBadge kind={entry.kind} />
                    <DateTime value={entry.recordedAt} className="text-neutral-600" />
                    {entry.sealNumber === null ? (
                      <span className="text-xs text-neutral-600">{t('trail.notSealed')}</span>
                    ) : (
                      <Link to={`/seals/${entry.sealNumber}`} className="text-xs text-accent-700 hover:underline">
                        {t('trail.seal', { number: entry.sealNumber })}
                      </Link>
                    )}
                  </div>
                  <TAccountGrid organization={organization} accounts={entry.tAccounts} />
                </li>
              ))}
            </ol>
            <section aria-labelledby="trail-net" className="flex flex-col gap-3 border-t border-neutral-200 pt-5">
              <h3 id="trail-net" className="text-sm font-semibold text-neutral-900">
                {t('trail.netEffect')}
              </h3>
              <p className="text-sm text-neutral-600">{t('trail.netEffectHint')}</p>
              <TAccountGrid organization={organization} accounts={trail.data.netEffect} linkEntries />
              <BalanceChecks organization={organization} checks={trail.data.checks} />
            </section>
          </>
        )}
      </CardBody>
    </Card>
  )
}
