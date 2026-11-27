import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Undo2 } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { lineAccountName } from '@/lib/accounts'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { useIdempotencyKey } from '@/lib/idempotency'
import { toMinor } from '@/lib/money'
import { problemMessage } from '@/lib/problems'
import { queryKeys, useEntry, useMembers, useTokens } from '@/lib/queries'
import type { Entry, Organization } from '@/lib/types'

/**
 * One journal entry: its lines in debit and credit columns, its totals per currency and its reversal. Only an
 * entry the API reverses by hand offers the action; one an operation recorded says that only its operation undoes it.
 */
export function EntryPage() {
  const { entryId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <EntryDetail key={`${active.id}/${entryId}`} organization={active} entryId={entryId} />
}

function EntryDetail({ organization, entryId }: { organization: Organization; entryId: string }) {
  const { t, i18n } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const entry = useEntry(organization.id, entryId)
  const members = useMembers(organization.id)
  const tokens = useTokens(organization.id, organization.permissions.includes('tokens.view'))
  const canRecord = organization.permissions.includes('entries.record')
  const idempotency = useIdempotencyKey()

  const reverse = useMutation({
    mutationFn: () =>
      api<Entry>(`/entries/${encodeURIComponent(entryId)}/reverse`, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor({ reverse: entryId }),
      }),
    onSuccess: async (reversal) => {
      idempotency.renew()
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.entries(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
      ])
      void navigate(`/entries/${reversal.id}`)
    },
  })

  const back = (
    <Link to="/entries" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('entry.back')}
    </Link>
  )

  if (entry.isPending) {
    return <p className="text-sm text-neutral-500">{t('app.loading')}</p>
  }
  if (entry.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert tone="error">{problemMessage(t, entry.error)}</Alert>
      </div>
    )
  }

  const data = entry.data
  const reversible = canRecord && data.reversible
  const operationOnly =
    !data.reversible &&
    data.reversedBy === null &&
    data.reverses === null &&
    (data.kind === 'incoming_payment' ||
      data.kind === 'payment_return' ||
      data.kind === 'hold_capture' ||
      data.kind === 'reconciliation_adjustment')
  const currencies = [...new Set(data.lines.map((line) => line.currency))].sort()
  const sideTotal = (currency: string, side: 'debit' | 'credit') =>
    data.lines
      .filter((line) => line.currency === currency && line.side === side)
      .reduce((sum, line) => sum + toMinor(line.amount), 0n)

  return (
    <div>
      {back}
      <div className="mt-4 flex items-start justify-between gap-4">
        <PageHeader title={data.description} description={t('entry.subtitle', { date: formatDateTime(data.recordedAt, i18n.language) })} />
        <div className="flex items-center gap-3">
          <EntryKindBadge kind={data.kind} />
          {reversible && (
            <Button
              variant="secondary"
              disabled={reverse.isPending}
              onClick={() => {
                if (window.confirm(t('entry.reverseConfirm', { description: data.description }))) {
                  reverse.mutate()
                }
              }}
            >
              <Undo2 className="size-4" aria-hidden />
              {reverse.isPending ? t('entry.reversing') : t('entry.reverse')}
            </Button>
          )}
        </div>
      </div>
      {reverse.isError && (
        <div className="mt-4">
          <Alert tone="error">{problemMessage(t, reverse.error)}</Alert>
        </div>
      )}
      {data.origin?.type === 'hold' && (
        <div className="mt-4">
          <Alert>
            {t('entry.holdNote')}{' '}
            <Link to={`/holds/${data.origin.id}`} className="font-medium underline">
              {t('entry.openHold')}
            </Link>
          </Alert>
        </div>
      )}
      {data.origin?.type === 'incoming_payment' && (
        <div className="mt-4">
          <Alert>
            {t('entry.paymentNote')}{' '}
            <Link to={`/payments/${data.origin.id}`} className="font-medium underline">
              {t('entry.openPayment')}
            </Link>
          </Alert>
        </div>
      )}
      {data.origin?.type === 'payment_return' && (
        <div className="mt-4">
          <Alert>{t('entry.paymentReturnNote')}</Alert>
        </div>
      )}
      {data.origin?.type === 'reconciliation_resolution' && (
        <div className="mt-4">
          <Alert>
            {t('entry.adjustmentNote')}{' '}
            <Link to={`/reconciliation/resolutions/${data.origin.id}`} className="font-medium underline">
              {t('entry.openDifference')}
            </Link>
          </Alert>
        </div>
      )}
      {data.origin?.type === 'payout' && (
        <div className="mt-4">
          <Alert>
            {t('entry.payoutNote')}{' '}
            <Link to={`/payouts/${data.origin.id}`} className="font-medium underline">
              {t('entry.openPayout')}
            </Link>
          </Alert>
        </div>
      )}
      {operationOnly && (
        <div className="mt-4">
          <Alert>{t('entry.operationNote')}</Alert>
        </div>
      )}
      {data.reverses !== null && (
        <div className="mt-4">
          <Alert>
            {t('entry.reversesNote')}{' '}
            <Link to={`/entries/${data.reverses}`} className="font-medium underline">
              {t('entry.openOriginal')}
            </Link>
          </Alert>
        </div>
      )}
      {data.reversedBy !== null && (
        <div className="mt-4">
          <Alert>
            {t('entry.reversedNote')}{' '}
            <Link to={`/entries/${data.reversedBy}`} className="font-medium underline">
              {t('entry.openReversal')}
            </Link>
          </Alert>
        </div>
      )}
      <div className="mt-8 flex flex-col gap-6">
        <Card className="overflow-x-auto">
          <CardHeader title={t('entry.lines')} description={t('entry.linesHint')} />
          <table className="w-full text-left text-sm">
            <thead className="border-b border-neutral-200 text-xs text-neutral-500">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">{t('entry.columns.number')}</th>
                <th scope="col" className="py-2 pr-4 font-medium">{t('entry.columns.account')}</th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">{t('entry.columns.debit')}</th>
                <th scope="col" className="py-2 pr-6 text-right font-medium">{t('entry.columns.credit')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {data.lines.map((line) => (
                <tr key={line.number}>
                  <td className="py-2.5 pr-4 pl-6 text-neutral-500">{line.number}</td>
                  <td className="py-2.5 pr-4">
                    <span className="mr-2 font-mono text-xs">{line.account.code}</span>
                    {lineAccountName(t, line.account)}
                  </td>
                  <td className="py-2.5 pr-4 text-right">
                    {line.side === 'debit' && <Money organizationId={organization.id} amount={line.amount} currency={line.currency} />}
                  </td>
                  <td className="py-2.5 pr-6 text-right">
                    {line.side === 'credit' && <Money organizationId={organization.id} amount={line.amount} currency={line.currency} />}
                  </td>
                </tr>
              ))}
            </tbody>
            <tfoot className="border-t border-neutral-200 font-medium">
              {currencies.map((currency) => (
                <tr key={currency}>
                  <td className="py-2.5 pr-4 pl-6" />
                  <th scope="row" className="py-2.5 pr-4 text-left">
                    {t('entry.totalIn', { currency })}
                  </th>
                  <td className="py-2.5 pr-4 text-right">
                    <Money organizationId={organization.id} amount={sideTotal(currency, 'debit')} currency={currency} />
                  </td>
                  <td className="py-2.5 pr-6 text-right">
                    <Money organizationId={organization.id} amount={sideTotal(currency, 'credit')} currency={currency} />
                  </td>
                </tr>
              ))}
            </tfoot>
          </table>
        </Card>
        <Card>
          <CardHeader title={t('entry.details')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('entry.kind'), value: <EntryKindBadge kind={data.kind} /> },
                { label: t('entry.recordedAt'), value: formatDateTime(data.recordedAt, i18n.language) },
                {
                  label: t('entry.recordedBy'),
                  value: actorName(t, members.data?.items, data.recordedBy, tokens.data?.items),
                },
                { label: t('entry.identifier'), value: <span className="font-mono text-xs">{data.id}</span> },
              ]}
            />
          </CardBody>
        </Card>
      </div>
    </div>
  )
}
