import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { LoadMore } from '@/components/ui/load-more'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { ShieldCheck, Stamp } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { queryKeys, useMembers, useSeals, useSealStatus, useTokens } from '@/lib/queries'
import type { Organization, SealNow, SealVerification } from '@/lib/types'

/**
 * The sealed ledger: every entry ends in one seal, and only in one; each seal keeps the digest of its entries and a
 * fingerprint chained to the seal before it. The page shows what waits for a seal, the seals, and, for owners and admins,
 * sealing now and verifying the chain. It leaves evidence of alteration; it does not prevent it.
 */
export function SealsPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Seals key={active.id} organization={active} />
}

function shortHash(hash: string | null): string {
  return hash === null ? '' : `${hash.slice(0, 12)}…${hash.slice(-6)}`
}

function Seals({ organization }: { organization: Organization }) {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const status = useSealStatus(organization.id)
  const seals = useSeals(organization.id)
  const members = useMembers(organization.id)
  const tokens = useTokens(organization.id, organization.permissions.includes('tokens.view'))
  const canManage = organization.permissions.includes('seals.manage')
  const [sealed, setSealed] = useState<SealNow | null>(null)
  const [verification, setVerification] = useState<SealVerification | null>(null)
  const items = seals.data?.pages.flatMap((page) => page.items) ?? []

  const sealNow = useMutation({
    mutationFn: () => api<SealNow>('/seals', { method: 'POST', organizationId: organization.id }),
    onSuccess: async (result) => {
      setSealed(result)
      await queryClient.invalidateQueries({ queryKey: queryKeys.seals(organization.id) })
    },
  })
  const verify = useMutation({
    mutationFn: () => api<SealVerification>('/seals/verification', { organizationId: organization.id }),
    onSuccess: (result) => setVerification(result),
  })

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader title={t('seals.title')} description={t('seals.description')} />
        {canManage && (
          <div className="flex gap-2">
            <Button variant="secondary" disabled={sealNow.isPending} onClick={() => sealNow.mutate()}>
              <Stamp className="size-4" aria-hidden />
              {sealNow.isPending ? t('seals.sealing') : t('seals.sealNow')}
            </Button>
            <Button variant="secondary" disabled={verify.isPending} onClick={() => verify.mutate()}>
              <ShieldCheck className="size-4" aria-hidden />
              {verify.isPending ? t('seals.verifying') : t('seals.verify')}
            </Button>
          </div>
        )}
      </div>
      <div className="mt-4">
        <Alert>{t('seals.note')}</Alert>
      </div>
      <div className="mt-6 flex flex-col gap-6">
        {sealNow.isError && <ErrorState of={sealNow} />}
        {sealed !== null && (
          <Alert tone="success">
            {sealed.created.length === 0
              ? t('seals.nothingToSeal')
              : t('seals.sealedNow', { count: sealed.created.length })}
          </Alert>
        )}
        {verify.isError && <ErrorState of={verify} />}
        {verification !== null && <VerificationResult verification={verification} />}
        <Card>
          <CardHeader title={t('seals.status.title')} />
          <CardBody>
            {status.isPending && <LoadingState />}
            {status.isError && <ErrorState of={status} />}
            {status.data !== undefined && (
              <dl className="grid gap-x-10 gap-y-3 sm:grid-cols-2 lg:grid-cols-4">
                <div>
                  <dt className="text-xs text-neutral-500">{t('seals.status.waiting')}</dt>
                  <dd className="text-lg font-semibold tabular-nums">{status.data.waitingEntries}</dd>
                </div>
                <div>
                  <dt className="text-xs text-neutral-500">{t('seals.status.oldest')}</dt>
                  <dd className="pt-1 text-sm">
                    {status.data.oldestWaitingSeconds === null
                      ? t('seals.status.none')
                      : t('seals.status.seconds', { count: status.data.oldestWaitingSeconds })}
                  </dd>
                </div>
                <div>
                  <dt className="text-xs text-neutral-500">{t('seals.status.last')}</dt>
                  <dd className="pt-1 text-sm">
                    {status.data.lastNumber === 0
                      ? t('seals.status.noSeal')
                      : t('seals.status.lastNumber', {
                          number: status.data.lastNumber,
                          date:
                            status.data.lastSealedAt === null
                              ? ''
                              : formatDateTime(status.data.lastSealedAt, i18n.language),
                        })}
                  </dd>
                </div>
                <div>
                  <dt className="text-xs text-neutral-500">{t('seals.status.lastFingerprint')}</dt>
                  <dd className="pt-1 font-mono text-xs break-all" title={status.data.lastSha256 ?? undefined}>
                    {shortHash(status.data.lastSha256)}
                  </dd>
                </div>
              </dl>
            )}
          </CardBody>
        </Card>
        {seals.isPending && <LoadingState />}
        {seals.isError && <ErrorState of={seals} />}
        {seals.isSuccess && items.length === 0 && <EmptyState>{t('seals.empty')}</EmptyState>}
        {items.length > 0 && (
          <Card>
            <DataTable label={t('seals.status.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('seals.columns.number')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('seals.columns.sealedAt')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('seals.columns.entries')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('seals.columns.lines')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('seals.columns.totals')}
                  </th>
                  <th scope="col" className="py-2 pr-6 font-medium">
                    {t('seals.columns.fingerprint')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {items.map((seal) => (
                  <tr key={seal.number} className="align-top">
                    <td className="py-2.5 pr-4 pl-6 font-medium tabular-nums">{seal.number}</td>
                    <td className="py-2.5 pr-4 text-neutral-600">
                      <div className="whitespace-nowrap">
                        <DateTime value={seal.sealedAt} />
                      </div>
                      <div className="text-xs text-neutral-500">
                        {actorName(t, members.data?.items, seal.sealedBy, tokens.data?.items)}
                      </div>
                    </td>
                    <td className="py-2.5 pr-4 text-right tabular-nums">
                      <Link
                        to={`/entries/${seal.firstEntryId}`}
                        className="text-accent-700 hover:underline"
                        title={t('seals.firstEntry')}
                      >
                        {seal.entryCount}
                      </Link>
                    </td>
                    <td className="py-2.5 pr-4 text-right tabular-nums">{seal.lineCount}</td>
                    <td className="py-2.5 pr-4">
                      {seal.totals.map((total) => (
                        <div key={total.currency}>
                          <Money organizationId={organization.id} amount={total.debits} currency={total.currency} />
                        </div>
                      ))}
                    </td>
                    <td className="py-2.5 pr-6 font-mono text-xs" title={seal.sha256}>
                      {shortHash(seal.sha256)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </DataTable>
            <div className="border-t border-neutral-200 px-6 py-3">
              <LoadMore
                hasNextPage={seals.hasNextPage}
                isFetchingNextPage={seals.isFetchingNextPage}
                fetchNextPage={seals.fetchNextPage}
                shown={items.length}
              />
            </div>
          </Card>
        )}
      </div>
    </div>
  )
}

/** The verification's result: intact, or the first seal that does not match and every finding. */
function VerificationResult({ verification }: { verification: SealVerification }) {
  const { t, i18n } = useTranslation()
  return (
    <Alert tone={verification.intact ? 'success' : 'error'}>
      <p className="font-medium">
        {verification.intact
          ? t('seals.verification.intact', {
              seals: t('counts.seals', { count: verification.seals }),
              entries: t('counts.entries', { count: verification.entries }),
            })
          : t('seals.verification.broken', { number: verification.firstMismatch?.sealNumber ?? 0 })}
      </p>
      <p className="mt-1 text-xs">
        {t('seals.verification.at', { date: formatDateTime(verification.verifiedAt, i18n.language) })}
      </p>
      {verification.mismatches.length > 0 && (
        <ul className="mt-2 list-disc pl-5">
          {verification.mismatches.map((mismatch, index) => (
            <li key={`${String(mismatch.sealNumber)}/${mismatch.problem}/${mismatch.entryId ?? String(index)}`}>
              {t(`seals.problems.${mismatch.problem}`, { number: mismatch.sealNumber })}
              {mismatch.entryId !== null && (
                <>
                  {' '}
                  <Link to={`/entries/${mismatch.entryId}`} className="font-mono text-xs underline">
                    {mismatch.entryId}
                  </Link>
                </>
              )}
            </li>
          ))}
        </ul>
      )}
      {verification.warnings.length > 0 && (
        <p className="mt-2">{t('seals.verification.warnings', { count: verification.warnings.length })}</p>
      )}
      <p className="mt-2 text-xs">{t('seals.verification.waiting', { count: verification.waiting.entries })}</p>
    </Alert>
  )
}
