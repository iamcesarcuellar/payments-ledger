import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft, Ban } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { OperationTrail } from '@/components/operation-trail'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { PayoutStatusBadge } from '@/components/payout-status-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { bankName } from '@/lib/payouts'
import { queryKeys, useMembers, usePayout, useTokens } from '@/lib/queries'
import type { Organization, Payout } from '@/lib/types'

/**
 * One payout: its amount and status, the wallet it left and the bank account it goes to, and its timeline, each step
 * with its entry and the bank's reason; what the bank's files said of it; and, for those who may, cancelling it while no
 * batch has taken it.
 */
export function PayoutPage() {
  const { payoutId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <PayoutDetail key={`${active.id}/${payoutId}`} organization={active} payoutId={payoutId} />
}

function PayoutDetail({ organization, payoutId }: { organization: Organization; payoutId: string }) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const payout = usePayout(organization.id, payoutId)
  const members = useMembers(organization.id)
  const tokens = useTokens(organization.id, organization.permissions.includes('tokens.view'))
  const cancel = useMutation({
    mutationFn: () =>
      api<Payout>(`/payouts/${encodeURIComponent(payoutId)}/cancel`, {
        method: 'POST',
        organizationId: organization.id,
      }),
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.payouts(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.entries(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) }),
      ]),
  })

  const back = (
    <Link to="/payouts" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('payout.back')}
    </Link>
  )

  if (payout.isPending) {
    return <LoadingState />
  }
  if (payout.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={payout} />
      </div>
    )
  }

  const data = payout.data
  const when = (iso: string) => formatDateTime(iso, i18n.language)
  const canCancel = organization.permissions.includes('payouts.request') && data.status === 'requested'
  const destination = data.destination

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={t('payout.title', { holder: data.wallet.holderName ?? data.wallet.id })}
          description={t('payout.subtitle', { date: when(data.requestedAt) })}
        />
        <div className="flex flex-wrap items-center gap-3">
          <PayoutStatusBadge status={data.status} />
          {canCancel && (
            <Button
              variant="secondary"
              disabled={cancel.isPending}
              onClick={handler(async () => {
                if (await confirm(t('payout.cancelConfirm'))) {
                  cancel.mutate()
                }
              })}
            >
              <Ban className="size-4" aria-hidden />
              {cancel.isPending ? t('payout.cancelling') : t('payout.cancel')}
            </Button>
          )}
        </div>
      </div>
      {cancel.isError && (
        <div className="mt-4">
          <ErrorState of={cancel} />
        </div>
      )}
      <div className="mt-4">
        <Alert tone={data.status === 'rejected' ? 'error' : data.status === 'paid' ? 'success' : 'info'}>
          {t(`payoutStatusNotes.${data.status}`, {
            reason: data.reason === null ? '' : t(`bankReasons.${data.reason}`),
          })}
          {data.creditedTo === 'payouts_to_return' && ` ${t('payout.toReturnNote')}`}
        </Alert>
      </div>
      {data.waitingReturn !== null && (
        <div className="mt-4">
          <Alert>
            {t('payout.waitingReturn', {
              reason: t(`bankReasons.${data.waitingReturn.reason}`),
              date: when(data.waitingReturn.receivedAt),
            })}
          </Alert>
        </div>
      )}
      <div className="mt-8 grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader title={t('payout.details')} />
          <CardBody>
            <DetailList
              items={[
                {
                  label: t('payout.amount'),
                  value: (
                    <Money
                      organizationId={organization.id}
                      amount={data.amount}
                      currency={data.currency}
                      className="font-semibold"
                    />
                  ),
                },
                { label: t('payout.status'), value: <PayoutStatusBadge status={data.status} /> },
                {
                  label: t('payout.wallet'),
                  value: (
                    <Link to={`/wallets/${data.wallet.id}`} className="font-medium text-accent-700 hover:underline">
                      {data.wallet.holderName ?? data.wallet.id}
                    </Link>
                  ),
                },
                ...(data.batchId === null || data.batchNumber === null
                  ? [{ label: t('payout.batch'), value: t('payouts.noBatch') }]
                  : [
                      {
                        label: t('payout.batch'),
                        value: (
                          <Link
                            to={`/payouts/batches/${data.batchId}`}
                            className="font-medium text-accent-700 hover:underline"
                          >
                            {t('payout.batchPosition', { number: data.batchNumber, position: data.batchPosition ?? 0 })}
                          </Link>
                        ),
                      },
                    ]),
                ...(data.reason === null
                  ? []
                  : [{ label: t('payout.reason'), value: t(`bankReasons.${data.reason}`) }]),
                ...(data.creditedTo === null
                  ? []
                  : [{ label: t('payout.creditedTo'), value: t(`creditedTo.${data.creditedTo}`) }]),
                {
                  label: t('payout.requestedBy'),
                  value: actorName(t, members.data?.items, data.requestedBy, tokens.data?.items),
                },
                {
                  label: t('payout.identifier'),
                  value: <span className="font-mono text-xs">{data.id.replaceAll('-', '')}</span>,
                },
              ]}
            />
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('payout.destination')} description={t('payout.destinationHint')} />
          <CardBody>
            {destination === null ? (
              <p className="text-sm text-neutral-600">{t('payout.noDestination')}</p>
            ) : (
              <DetailList
                items={[
                  { label: t('destinations.bank'), value: `${bankName(t, destination)} · ${destination.bankCode}` },
                  { label: t('destinations.accountType'), value: t(`bankAccountTypes.${destination.accountType}`) },
                  {
                    label: t('destinations.accountNumber'),
                    value: <span className="font-mono text-xs">{destination.accountNumber}</span>,
                  },
                  { label: t('destinations.holder'), value: destination.holder.name },
                  {
                    label: t('destinations.document'),
                    value: `${t(`documentTypes.${destination.holder.documentType}`)} ${destination.holder.documentNumber}`,
                  },
                ]}
              />
            )}
          </CardBody>
        </Card>
      </div>
      <Card className="mt-6">
        <CardHeader title={t('payout.timeline')} description={t('payout.timelineHint')} />
        <CardBody>
          <ol className="flex flex-col gap-4">
            {data.steps.map((step) => (
              <li
                key={`${step.step}/${step.at}`}
                className="flex flex-wrap items-start justify-between gap-3 border-b border-neutral-100 pb-3 last:border-b-0 last:pb-0"
              >
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <PayoutStatusBadge status={step.step} />
                    <span className="text-sm text-neutral-600">{when(step.at)}</span>
                  </div>
                  <p className="mt-1 text-sm text-neutral-700">
                    {t(`payoutSteps.${step.step}`, {
                      reason: step.reason === null ? '' : t(`bankReasons.${step.reason}`),
                      number: step.batchNumber ?? '',
                    })}
                    {step.creditedTo !== null && ` ${t(`payoutCredits.${step.creditedTo}`)}`}
                  </p>
                  {step.by !== null && step.step !== 'paid' && step.step !== 'rejected' && step.step !== 'returned' && (
                    <p className="text-xs text-neutral-500">
                      {t('payout.stepBy', { name: actorName(t, members.data?.items, step.by, tokens.data?.items) })}
                    </p>
                  )}
                </div>
                {step.entryId !== null && (
                  <Link to={`/entries/${step.entryId}`} className="text-sm font-medium text-accent-700 hover:underline">
                    {t('payout.openEntry')}
                  </Link>
                )}
              </li>
            ))}
          </ol>
        </CardBody>
      </Card>
      {data.bankAnswers.length > 0 && (
        <Card className="mt-6">
          <CardHeader title={t('payout.bankAnswers')} description={t('payout.bankAnswersHint')} />
          <DataTable label={t('payout.bankAnswers')}>
            <thead className="border-b border-neutral-200 text-xs text-neutral-500">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                  {t('payout.answerColumns.recordedAt')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('payout.answerColumns.answer')}
                </th>
                <th scope="col" className="py-2 pr-6 font-medium">
                  {t('payout.answerColumns.outcome')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {data.bankAnswers.map((answer) => (
                <tr key={`${answer.recordedAt}/${answer.answer}/${answer.outcome}`}>
                  <td className="py-2.5 pr-4 pl-6 whitespace-nowrap text-neutral-600">{when(answer.recordedAt)}</td>
                  <td className="py-2.5 pr-4">
                    {t(`bankAnswers.${answer.answer}`)}
                    {answer.reason !== null && (
                      <span className="text-xs text-neutral-500"> · {t(`bankReasons.${answer.reason}`)}</span>
                    )}
                  </td>
                  <td className="py-2.5 pr-6">{t(`bankAnswerOutcomes.${answer.outcome}`)}</td>
                </tr>
              ))}
            </tbody>
          </DataTable>
        </Card>
      )}
      <div className="mt-6">
        <OperationTrail organization={organization} origins={[`payout:${data.id}`]} />
      </div>
    </div>
  )
}
