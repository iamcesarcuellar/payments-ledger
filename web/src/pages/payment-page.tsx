import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Identifier } from '@/components/identifier'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft, HandCoins, Undo2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { PaymentStatusBadge, ReturnStatusBadge } from '@/components/payment-status-badge'
import { OperationTrail } from '@/components/operation-trail'
import { PaymentRefundsCard, RefundForm } from '@/components/payment-refunds'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Select } from '@/components/ui/input'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { formatDelay } from '@/lib/delays'
import { formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { formatMoney, minorUnitsOf, toMinor } from '@/lib/money'
import { keyTypeName } from '@/lib/payments'
import { limitsText } from '@/lib/pricing'
import { queryKeys, useCurrencies, useMembers, usePayment, usePaymentRefunds } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import { formatRate } from '@/lib/rates'
import {
  RETURN_REASONS,
  type Charge,
  type Organization,
  type Payment,
  type PaymentCharges,
  type ReturnReason,
} from '@/lib/types'

/**
 * One incoming payment: its status and the instant of each step, who paid (as the rail delivered it), the key and
 * reference it came with, the wallet and the entry, what it was charged when it was credited, its refunds and its return,
 * with the actions to refund it and to return it for those who may.
 */
export function PaymentPage() {
  const { paymentId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <PaymentDetail key={`${active.id}/${paymentId}`} organization={active} paymentId={paymentId} />
}

function PaymentDetail({ organization, paymentId }: { organization: Organization; paymentId: string }) {
  const { t, i18n } = useTranslation()
  const payment = usePayment(organization.id, paymentId)
  const members = useMembers(organization.id)
  const canReturn = organization.permissions.includes('payments.return')
  const canRefund = organization.permissions.includes('payments.refund')
  const [returning, setReturning] = useState(false)
  const [refunding, setRefunding] = useState(false)

  const back = (
    <Link to="/payments" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('payment.back')}
    </Link>
  )

  if (payment.isPending) {
    return <LoadingState />
  }
  if (payment.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={payment} />
      </div>
    )
  }

  const data = payment.data
  // A payment is either refunded in parts or returned whole: one with refunds pending or completed is not returned, and
  // one returned, or with a return pending, is not refunded.
  const refunded = toMinor(data.refundedAmount) + toMinor(data.refundPendingAmount)
  const refundable = data.amount === null ? 0n : toMinor(data.amount) - refunded
  const returnable =
    (data.status === 'completed' || data.status === 'unapplied') &&
    data.latestReturn?.status !== 'pending' &&
    refunded === 0n
  const canBeRefunded = data.status === 'completed' && data.latestReturn?.status !== 'pending' && refundable > 0n
  const when = (iso: string | null) => (iso === null ? '' : formatDateTime(iso, i18n.language))
  const latest = data.latestReturn

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={t('payment.title', {
            payer: data.payer.name === '' ? t('payments.unnamedPayer') : systemText(t, data.payer.name),
          })}
          description={t('payment.subtitle', { date: when(data.receivedAt) })}
        />
        <div className="flex flex-wrap items-center gap-3">
          <PaymentStatusBadge status={data.status} />
          {canRefund && canBeRefunded && !refunding && !returning && (
            <Button variant="secondary" onClick={() => setRefunding(true)}>
              <HandCoins className="size-4" aria-hidden />
              {t('payment.refund')}
            </Button>
          )}
          {canReturn && returnable && !returning && !refunding && (
            <Button variant="secondary" onClick={() => setReturning(true)}>
              <Undo2 className="size-4" aria-hidden />
              {t('payment.return')}
            </Button>
          )}
        </div>
      </div>
      {data.reason !== null && (
        <div className="mt-4">
          <Alert tone={data.status === 'rejected' || data.status === 'failed' ? 'error' : 'info'}>
            {t(`paymentStatusNotes.${data.status}`, { reason: t(`paymentReasons.${data.reason}`) })}
          </Alert>
        </div>
      )}
      {data.status === 'accepted' && (
        <div className="mt-4">
          <Alert>{t('paymentStatusNotes.accepted')}</Alert>
        </div>
      )}
      {data.status === 'unapplied' && (
        <div className="mt-4">
          <Alert>{t('paymentStatusNotes.unapplied')}</Alert>
        </div>
      )}
      {returning && (
        <div className="mt-6">
          <ReturnForm organization={organization} payment={data} onDone={() => setReturning(false)} />
        </div>
      )}
      {refunding && (
        <div className="mt-6">
          <RefundForm
            organization={organization}
            payment={data}
            refundable={refundable}
            onDone={() => setRefunding(false)}
          />
        </div>
      )}
      <div className="mt-8 grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader title={t('payment.details')} />
          <CardBody>
            <DetailList
              items={[
                {
                  label: t('payment.amount'),
                  value:
                    data.amount === null ? (
                      t('payments.unreadableAmount')
                    ) : (
                      <Money
                        organizationId={organization.id}
                        amount={data.amount}
                        currency={data.currency}
                        className="font-semibold"
                      />
                    ),
                },
                { label: t('payment.status'), value: <PaymentStatusBadge status={data.status} /> },
                {
                  label: t('payment.key'),
                  value: t('payments.byKey', { type: keyTypeName(t, data.key.type), value: data.key.value }),
                },
                { label: t('payment.reference'), value: data.reference ?? t('payment.noReference') },
                {
                  label: t('payment.wallet'),
                  value:
                    data.wallet === null ? (
                      t('payments.noWallet')
                    ) : (
                      <Link to={`/wallets/${data.wallet.id}`} className="font-medium text-accent-700 hover:underline">
                        {data.wallet.holderName ?? data.wallet.id}
                      </Link>
                    ),
                },
                {
                  label: t('payment.entry'),
                  value:
                    data.entryId === null ? (
                      t('payment.noEntry')
                    ) : (
                      <Link to={`/entries/${data.entryId}`} className="font-medium text-accent-700 hover:underline">
                        {t('payment.openEntry')}
                      </Link>
                    ),
                },
                { label: t('payment.railTransactionId'), value: <Identifier value={data.railTransactionId} /> },
                { label: t('payment.endToEndId'), value: <Identifier value={data.endToEndId} /> },
              ]}
            />
          </CardBody>
        </Card>
        <div className="flex flex-col gap-6">
          <Card>
            <CardHeader title={t('payment.payer')} description={t('payment.payerHint')} />
            <CardBody>
              <DetailList
                items={[
                  {
                    label: t('payment.payerName'),
                    value: data.payer.name === '' ? t('payments.unnamedPayer') : systemText(t, data.payer.name),
                  },
                  {
                    label: t('payment.payerAccount'),
                    value: <span className="font-mono text-xs">{data.payer.account ?? ''}</span>,
                  },
                  { label: t('payment.payerParticipant'), value: <Identifier value={data.payer.participant} /> },
                ]}
              />
            </CardBody>
          </Card>
          <Card>
            <CardHeader title={t('payment.timeline')} />
            <CardBody>
              <DetailList
                items={[
                  { label: t('payment.orderedAt'), value: when(data.orderedAt) },
                  { label: t('payment.receivedAt'), value: when(data.receivedAt) },
                  { label: t('payment.decidedAt'), value: when(data.decidedAt) },
                  ...(data.settledAt === null ? [] : [{ label: t('payment.settledAt'), value: when(data.settledAt) }]),
                  ...(data.failedAt === null ? [] : [{ label: t('payment.failedAt'), value: when(data.failedAt) }]),
                  ...(data.returnedAt === null
                    ? []
                    : [{ label: t('payment.returnedAt'), value: when(data.returnedAt) }]),
                ]}
              />
            </CardBody>
          </Card>
        </div>
      </div>
      {data.charges !== null && <ChargesCard organization={organization} payment={data} charges={data.charges} />}
      {(data.status === 'completed' || refunded > 0n) && (
        <PaymentRefundsCard organization={organization} payment={data} />
      )}
      {data.entryId !== null && (
        <div className="mt-6">
          <PaymentTrail organization={organization} payment={data} />
        </div>
      )}
      {latest !== null && (
        <Card className="mt-6">
          <CardHeader title={t('payment.returnTitle')} description={t(`returnStatusNotes.${latest.status}`)} />
          <CardBody>
            <DetailList
              items={[
                { label: t('payment.returnStatus'), value: <ReturnStatusBadge status={latest.status} /> },
                { label: t('payment.returnReason'), value: t(`returnReasons.${latest.reason}`) },
                {
                  label: t('payment.returnRequested'),
                  value: t('payment.returnRequestedBy', {
                    date: when(latest.requestedAt),
                    name: actorName(t, members.data?.items, latest.requestedBy),
                  }),
                },
                ...(latest.resolvedAt === null
                  ? []
                  : [{ label: t('payment.returnResolvedAt'), value: when(latest.resolvedAt) }]),
                ...(latest.rejectionReason === null
                  ? []
                  : [{ label: t('payment.returnRejection'), value: t(`paymentReasons.${latest.rejectionReason}`) }]),
                ...(latest.holdId === null
                  ? []
                  : [
                      {
                        label: t('payment.returnHold'),
                        value: (
                          <Link to={`/holds/${latest.holdId}`} className="font-medium text-accent-700 hover:underline">
                            {t('payment.openHold')}
                          </Link>
                        ),
                      },
                    ]),
                ...(latest.entryId === null
                  ? []
                  : [
                      {
                        label: t('payment.returnEntry'),
                        value: (
                          <Link
                            to={`/entries/${latest.entryId}`}
                            className="font-medium text-accent-700 hover:underline"
                          >
                            {t('payment.openEntry')}
                          </Link>
                        ),
                      },
                    ]),
                ...(toMinor(latest.chargesAmount) > 0n
                  ? [
                      {
                        label: t('payment.returnCharges'),
                        value: (
                          <Money
                            organizationId={organization.id}
                            amount={latest.chargesAmount}
                            currency={latest.currency}
                          />
                        ),
                      },
                    ]
                  : []),
                ...(latest.chargesEntryId === null
                  ? []
                  : [
                      {
                        label: t('payment.returnChargesEntry'),
                        value: (
                          <Link
                            to={`/entries/${latest.chargesEntryId}`}
                            className="font-medium text-accent-700 hover:underline"
                          >
                            {t('payment.openEntry')}
                          </Link>
                        ),
                      },
                    ]),
              ]}
            />
          </CardBody>
        </Card>
      )}
    </div>
  )
}

/**
 * What the payment was charged when it was credited, in the order the charges were applied (the fee, its VAT, then
 * the withholdings), the net its wallet received, and when that net is or was available. A charge cut to fit says
 * what its rate gave; charges a completed return undid say so.
 */
function ChargesCard({
  organization,
  payment,
  charges,
}: {
  organization: Organization
  payment: Payment
  charges: PaymentCharges
}) {
  const { t, i18n } = useTranslation()
  const currencies = useCurrencies(organization.id)
  const minorUnits = minorUnitsOf(currencies.data?.items, charges.currency)
  const money = (amount: number) => formatMoney(t, i18n.language, amount, charges.currency, minorUnits)
  const rate = (value: number) => formatRate(t, i18n.language, value)
  const terms = (item: Charge) => {
    const fixed = item.fixedAmount ?? 0
    if (item.concept !== 'fee' || fixed === 0) {
      return rate(item.rate)
    }
    return item.rate === 0 ? money(fixed) : t('charges.rateAndFixed', { rate: rate(item.rate), fixed: money(fixed) })
  }
  const limits = (item: Charge) =>
    item.concept === 'fee'
      ? limitsText(
          t,
          i18n.language,
          { minimumAmount: item.minimumAmount, maximumAmount: item.maximumAmount, currency: charges.currency },
          minorUnits,
        )
      : null
  const delay = formatDelay(t, i18n.language, charges.releaseDelaySeconds)
  const availability =
    charges.releaseDelaySeconds === 0
      ? t('charges.availableAtOnce')
      : payment.availableAt === null
        ? delay
        : t('charges.availableFrom', { date: formatDateTime(payment.availableAt, i18n.language), delay })

  return (
    <Card className="mt-6">
      <CardHeader title={t('charges.title')} description={t('charges.hint')} />
      {charges.undoneAt !== null && (
        <div className="px-6 pt-4">
          <Alert>{t('charges.undoneNote', { date: formatDateTime(charges.undoneAt, i18n.language) })}</Alert>
        </div>
      )}
      <DataTable label={t('charges.title')}>
        <thead className="border-b border-neutral-200 text-xs text-neutral-500">
          <tr>
            <th scope="col" className="py-2 pr-4 pl-6 font-medium">
              {t('charges.columns.concept')}
            </th>
            <th scope="col" className="py-2 pr-4 font-medium">
              {t('charges.columns.rate')}
            </th>
            <th scope="col" className="py-2 pr-4 text-right font-medium">
              {t('charges.columns.base')}
            </th>
            <th scope="col" className="py-2 pr-6 text-right font-medium">
              {t('charges.columns.amount')}
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-neutral-100">
          <tr>
            <th scope="row" className="py-2.5 pr-4 pl-6 text-left font-normal">
              {t('charges.paymentAmount')}
            </th>
            <td className="py-2.5 pr-4" />
            <td className="py-2.5 pr-4" />
            <td className="py-2.5 pr-6 text-right">
              <Money organizationId={organization.id} amount={charges.amount} currency={charges.currency} />
            </td>
          </tr>
          {charges.items.map((item) => {
            const bounds = limits(item)
            return (
              <tr key={item.number}>
                <th scope="row" className="py-2.5 pr-4 pl-6 text-left font-normal">
                  {t(`chargeConcepts.${item.concept}`, { name: item.name ?? '' })}
                  {item.tax !== null && (
                    <div className="text-xs text-neutral-500">{t(`withholdingTaxes.${item.tax}`)}</div>
                  )}
                </th>
                <td className="py-2.5 pr-4 tabular-nums">
                  <span className="whitespace-nowrap">{terms(item)}</span>
                  {bounds !== null && <div className="text-xs text-neutral-500">{bounds}</div>}
                </td>
                <td className="py-2.5 pr-4 text-right">
                  <Money organizationId={organization.id} amount={item.base} currency={charges.currency} />
                </td>
                <td className="py-2.5 pr-6 text-right">
                  <Money organizationId={organization.id} amount={item.amount} currency={charges.currency} />
                  {toMinor(item.amount) < toMinor(item.calculatedAmount) && (
                    <div className="text-xs text-amber-700">
                      {t('charges.cut', { amount: money(item.calculatedAmount) })}
                    </div>
                  )}
                </td>
              </tr>
            )
          })}
        </tbody>
        <tfoot className="border-t border-neutral-200 font-medium">
          <tr>
            <th scope="row" colSpan={3} className="py-2.5 pr-4 pl-6 text-left">
              {t('charges.charged')}
            </th>
            <td className="py-2.5 pr-6 text-right">
              <Money organizationId={organization.id} amount={charges.charged} currency={charges.currency} />
            </td>
          </tr>
          <tr>
            <th scope="row" colSpan={3} className="py-2.5 pr-4 pl-6 text-left">
              {t('charges.net')}
            </th>
            <td className="py-2.5 pr-6 text-right">
              <Money
                organizationId={organization.id}
                amount={charges.net}
                currency={charges.currency}
                className="font-semibold"
              />
            </td>
          </tr>
        </tfoot>
      </DataTable>
      <CardBody className="border-t border-neutral-200">
        <DetailList
          items={[
            { label: t('charges.available'), value: availability },
            ...(payment.releaseHoldId === null
              ? []
              : [
                  {
                    label: t('charges.releaseHold'),
                    value: (
                      <Link
                        to={`/holds/${payment.releaseHoldId}`}
                        className="font-medium text-accent-700 hover:underline"
                      >
                        {t('payment.openHold')}
                      </Link>
                    ),
                  },
                ]),
            {
              label: t('charges.entry'),
              value:
                payment.entryId === null ? (
                  t('payment.noEntry')
                ) : (
                  <Link to={`/entries/${payment.entryId}`} className="font-medium text-accent-700 hover:underline">
                    {t('payment.openEntry')}
                  </Link>
                ),
            },
          ]}
        />
      </CardBody>
    </Card>
  )
}

/** Returns the payment, whole, with a reason, after a confirmation. The idempotency key covers every retry. */
function ReturnForm({
  organization,
  payment,
  onDone,
}: {
  organization: Organization
  payment: Payment
  onDone: () => void
}) {
  const { t } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const { keyFor, renew } = useIdempotencyKey()
  const [reason, setReason] = useState<ReturnReason>(
    payment.status === 'unapplied' ? 'wallet_closed' : 'requested_by_holder',
  )
  const submit = useMutation({
    mutationFn: () => {
      const body = { reason }
      return api<Payment>(`/payments/${encodeURIComponent(payment.id)}/return`, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
        body,
      })
    },
    onSuccess: () => {
      renew()
      onDone()
    },
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.payments(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.holds(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.entries(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) }),
      ]),
  })

  return (
    <Card>
      <CardHeader
        title={t('payment.returnFormTitle')}
        description={t(`payment.returnFormHint_${payment.status === 'unapplied' ? 'unapplied' : 'completed'}`)}
      />
      <CardBody className="flex flex-col gap-4">
        <div className="max-w-sm">
          <Field label={t('payment.returnReason')} htmlFor="returnReason">
            <Select
              id="returnReason"
              value={reason}
              onChange={(event) => setReason(event.target.value as ReturnReason)}
            >
              {RETURN_REASONS.map((code) => (
                <option key={code} value={code}>
                  {t(`returnReasons.${code}`)}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        {submit.isError && <ErrorState of={submit} />}
        <div className="flex gap-3">
          <Button
            disabled={submit.isPending}
            onClick={handler(async () => {
              if (await confirm(t('payment.returnConfirm'))) {
                submit.mutate()
              }
            })}
          >
            {submit.isPending ? t('payment.returning') : t('payment.returnSubmit')}
          </Button>
          <Button variant="secondary" disabled={submit.isPending} onClick={onDone}>
            {t('common.cancel')}
          </Button>
        </div>
      </CardBody>
    </Card>
  )
}

/**
 * The trail of the payment (ADR 118): its own entry, its return's and its refunds', in order; or the trail of only its
 * return or of one of its refunds.
 */
function PaymentTrail({ organization, payment }: { organization: Organization; payment: Payment }) {
  const { t } = useTranslation()
  const refunds = usePaymentRefunds(organization.id, payment.id)
  const latest = payment.latestReturn
  const returnOrigins =
    latest === null ? [] : [`payment_return:${latest.id}`, ...(latest.holdId === null ? [] : [`hold:${latest.holdId}`])]
  const refundScopes = (refunds.data?.items ?? []).map((refund, index) => ({
    id: refund.id,
    label: t('trail.scopes.refund', { number: index + 1 }),
    origins: [`hold:${refund.holdId}`],
  }))
  const scopes = [
    {
      id: 'payment',
      label: t('trail.scopes.payment'),
      origins: [`incoming_payment:${payment.id}`, ...returnOrigins, ...refundScopes.flatMap((scope) => scope.origins)],
    },
    ...(latest === null ? [] : [{ id: 'return', label: t('trail.scopes.return'), origins: returnOrigins }]),
    ...refundScopes,
  ]
  const [chosen, setChosen] = useState('payment')
  const scope = scopes.find((candidate) => candidate.id === chosen) ?? scopes[0]
  return (
    <div className="flex flex-col gap-3">
      {scopes.length > 1 && (
        <div className="max-w-xs">
          <Field label={t('trail.scope')} htmlFor="trailScope">
            <Select id="trailScope" value={scope?.id} onChange={(event) => setChosen(event.target.value)}>
              {scopes.map((candidate) => (
                <option key={candidate.id} value={candidate.id}>
                  {candidate.label}
                </option>
              ))}
            </Select>
          </Field>
        </div>
      )}
      {scope !== undefined && <OperationTrail organization={organization} origins={scope.origins} />}
    </div>
  )
}
