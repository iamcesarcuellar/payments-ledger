import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Money } from '@/components/money'
import { RefundStatusBadge } from '@/components/payout-status-badge'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { formatMoney, minorUnitsOf, parseAmount, toJsonAmount } from '@/lib/money'
import { queryKeys, useCurrencies, useMembers, usePaymentRefunds, useTokens } from '@/lib/queries'
import { REFUND_REASONS, type Organization, type Payment, type PaymentRefund, type RefundReason } from '@/lib/types'

/**
 * What the payment has refunded and is refunding, and each refund with its status, its reason, its hold and its entry.
 * A refund gives the payer back part or all of the payment through the rail; the payment's charges stay as they were.
 */
export function PaymentRefundsCard({ organization, payment }: { organization: Organization; payment: Payment }) {
  const { t, i18n } = useTranslation()
  const refunds = usePaymentRefunds(organization.id, payment.id)
  const members = useMembers(organization.id)
  const tokens = useTokens(organization.id, organization.permissions.includes('tokens.view'))
  const items = refunds.data?.items ?? []
  const when = (iso: string) => formatDateTime(iso, i18n.language)

  return (
    <Card className="mt-6">
      <CardHeader title={t('refunds.title')} description={t('refunds.hint')} />
      <CardBody className="flex flex-col gap-4">
        <div className="flex flex-wrap gap-x-10 gap-y-3">
          <div>
            <div className="text-xs text-neutral-500">{t('refunds.refunded')}</div>
            <Money
              organizationId={organization.id}
              amount={payment.refundedAmount}
              currency={payment.currency}
              className="text-lg font-semibold"
            />
          </div>
          <div>
            <div className="text-xs text-neutral-500">{t('refunds.pending')}</div>
            <Money
              organizationId={organization.id}
              amount={payment.refundPendingAmount}
              currency={payment.currency}
              className="text-lg font-semibold"
            />
          </div>
        </div>
        {refunds.isError && <ErrorState of={refunds} />}
        {refunds.isSuccess && items.length === 0 && <p className="text-sm text-neutral-600">{t('refunds.none')}</p>}
        {items.length > 0 && (
          <ul className="divide-y divide-neutral-100 text-sm">
            {items.map((refund) => (
              <li key={refund.id} className="flex flex-wrap items-start justify-between gap-3 py-3">
                <span className="min-w-0">
                  <span className="flex flex-wrap items-center gap-2">
                    <RefundStatusBadge status={refund.status} />
                    <span className="font-medium">{t(`refundReasons.${refund.reason}`)}</span>
                  </span>
                  <span className="mt-1 block text-xs text-neutral-500">
                    {t('refunds.requestedBy', {
                      date: when(refund.requestedAt),
                      name: actorName(t, members.data?.items, refund.requestedBy, tokens.data?.items),
                    })}
                    {refund.resolvedAt !== null && ` · ${t('refunds.resolvedAt', { date: when(refund.resolvedAt) })}`}
                  </span>
                  {refund.rejectionReason !== null && (
                    <span className="block text-xs text-red-700">
                      {t('refunds.rejection', { reason: t(`paymentReasons.${refund.rejectionReason}`) })}
                    </span>
                  )}
                  <span className="mt-1 flex flex-wrap gap-x-4 text-xs">
                    <Link to={`/holds/${refund.holdId}`} className="font-medium text-accent-700 hover:underline">
                      {t('refunds.openHold')}
                    </Link>
                    {refund.entryId !== null && (
                      <Link to={`/entries/${refund.entryId}`} className="font-medium text-accent-700 hover:underline">
                        {t('refunds.openEntry')}
                      </Link>
                    )}
                  </span>
                </span>
                <Money
                  organizationId={organization.id}
                  amount={refund.amount}
                  currency={refund.currency}
                  className="font-medium"
                />
              </li>
            ))}
          </ul>
        )}
      </CardBody>
    </Card>
  )
}

/**
 * Refunds part or all of the payment, up to what is left of it, with a reason, after a confirmation. The idempotency key
 * covers every retry of one refund.
 */
export function RefundForm({
  organization,
  payment,
  refundable,
  onDone,
}: {
  organization: Organization
  payment: Payment
  refundable: bigint
  onDone: () => void
}) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const currencies = useCurrencies(organization.id)
  const minorUnits = minorUnitsOf(currencies.data?.items, payment.currency)
  const { keyFor, renew } = useIdempotencyKey()
  const [amountText, setAmountText] = useState('')
  const [reason, setReason] = useState<RefundReason>('requested_by_payer')
  const amount = parseAmount(amountText, minorUnits)
  const tooMuch = amount !== null && amount > refundable
  const submit = useMutation({
    mutationFn: () => {
      if (amount === null) {
        throw new Error('no amount')
      }
      const body = { amount: toJsonAmount(amount), reason }
      return api<PaymentRefund>(`/payments/${encodeURIComponent(payment.id)}/refunds`, {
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
  const left = formatMoney(t, i18n.language, refundable, payment.currency, minorUnits)

  return (
    <Card>
      <CardHeader title={t('refunds.formTitle')} description={t('refunds.formHint')} />
      <CardBody className="flex flex-col gap-4">
        <div className="flex flex-wrap items-end gap-3">
          <div className="w-48">
            <Field label={t('refunds.amount')} htmlFor="refundAmount" hint={t('refunds.amountHint', { amount: left })}>
              <Input
                id="refundAmount"
                inputMode="decimal"
                autoComplete="off"
                value={amountText}
                onChange={(event) => setAmountText(event.target.value)}
              />
            </Field>
          </div>
          <div className="w-64">
            <Field label={t('refunds.reason')} htmlFor="refundReason">
              <Select
                id="refundReason"
                value={reason}
                onChange={(event) => setReason(event.target.value as RefundReason)}
              >
                {REFUND_REASONS.map((code) => (
                  <option key={code} value={code}>
                    {t(`refundReasons.${code}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
        </div>
        {tooMuch && <Alert tone="error">{t('refunds.tooMuch', { amount: left })}</Alert>}
        {submit.isError && <ErrorState of={submit} />}
        <div className="flex gap-3">
          <Button
            disabled={submit.isPending || amount === null || tooMuch}
            onClick={handler(async () => {
              if (
                amount !== null &&
                (await confirm(
                  t('refunds.confirm', {
                    amount: formatMoney(t, i18n.language, amount, payment.currency, minorUnits),
                  }),
                ))
              ) {
                submit.mutate()
              }
            })}
          >
            {submit.isPending ? t('refunds.submitting') : t('refunds.submit')}
          </Button>
          <Button variant="secondary" disabled={submit.isPending} onClick={onDone}>
            {t('common.cancel')}
          </Button>
        </div>
      </CardBody>
    </Card>
  )
}
