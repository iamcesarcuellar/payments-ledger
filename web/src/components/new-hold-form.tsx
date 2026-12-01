import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ErrorState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { AccountPicker, type PickedAccount } from '@/components/account-picker'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { useIdempotencyKey } from '@/lib/idempotency'
import { minorUnitsOf, parseAmount, toJsonAmount } from '@/lib/money'
import { queryKeys, useCurrencies } from '@/lib/queries'
import type { Hold, Organization } from '@/lib/types'

/** How long a hold may last, in seconds, as the API takes it: from 1 minute to 30 days, 7 days by default. */
const EXPIRIES = [
  { seconds: 60, key: 'oneMinute' },
  { seconds: 3_600, key: 'oneHour' },
  { seconds: 86_400, key: 'oneDay' },
  { seconds: 604_800, key: 'sevenDays' },
  { seconds: 2_592_000, key: 'thirtyDays' },
] as const
const DEFAULT_EXPIRY = 604_800

interface CreateHoldBody {
  accountId: string
  amount: number
  currency: string
  expiresIn: number
  description: string
}

/**
 * Places a hold on an account that may not go negative: chosen with the picker, or fixed when the form
 * opens from a wallet. The amount is typed in major units and kept as BigInt minor units; the form keeps
 * one idempotency key across retries of the same submission.
 */
export function NewHoldForm({
  organization,
  account: fixed,
  onCancel,
}: {
  organization: Organization
  account?: PickedAccount
  onCancel: () => void
}) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const currencies = useCurrencies(organization.id)
  const idempotency = useIdempotencyKey()
  const [account, setAccount] = useState<PickedAccount | null>(fixed ?? null)
  const [amount, setAmount] = useState('')
  const [expiresIn, setExpiresIn] = useState(DEFAULT_EXPIRY)
  const [description, setDescription] = useState('')

  const minorUnits = account === null ? 2 : minorUnitsOf(currencies.data?.items, account.currency)
  const minor = amount.trim() === '' ? null : parseAmount(amount, minorUnits)
  const invalid = amount.trim() !== '' && minor === null
  const ready = account !== null && minor !== null && description.trim() !== ''

  const create = useMutation({
    mutationFn: (body: CreateHoldBody) =>
      api<Hold>('/holds', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor(body),
      }),
    onSuccess: async (hold) => {
      idempotency.renew()
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.holds(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
      ])
      void navigate(`/holds/${hold.id}`)
    },
  })

  const submit = () => {
    if (account === null || minor === null) return
    create.mutate({
      accountId: account.id,
      amount: toJsonAmount(minor),
      currency: account.currency,
      expiresIn,
      description: description.trim(),
    })
  }

  return (
    <Card>
      <CardHeader title={t('holds.form.title')} description={t('holds.form.hint')} />
      <CardBody>
        <form
          className="flex flex-col gap-4"
          onSubmit={(event) => {
            event.preventDefault()
            if (ready) submit()
          }}
        >
          <Field label={t('holds.form.account')} htmlFor="newHoldAccount">
            {fixed === undefined ? (
              <AccountPicker
                organizationId={organization.id}
                id="newHoldAccount"
                label={t('holds.form.account')}
                value={account}
                onChange={setAccount}
                holdable
              />
            ) : (
              <div
                id="newHoldAccount"
                className="flex h-9 items-center rounded-md border border-neutral-300 bg-neutral-50 px-3 text-sm"
              >
                <span className="min-w-0 truncate">
                  <span className="mr-1.5 font-mono text-xs">{fixed.code}</span>
                  {fixed.name}
                  <span className="ml-1.5 text-xs text-neutral-500">{fixed.currency}</span>
                </span>
              </div>
            )}
          </Field>
          <div className="grid gap-4 md:grid-cols-2">
            <Field
              label={t('holds.form.amount', { currency: account?.currency ?? '' })}
              htmlFor="newHoldAmount"
              hint={t('holds.form.amountHint')}
            >
              <Input
                id="newHoldAmount"
                inputMode="decimal"
                autoComplete="off"
                required
                placeholder={t('holds.form.amountPlaceholder')}
                aria-invalid={invalid}
                className={cn('text-right tabular-nums', invalid && 'border-red-400')}
                value={amount}
                onChange={(event) => setAmount(event.target.value)}
              />
            </Field>
            <Field label={t('holds.form.expiresIn')} htmlFor="newHoldExpiry" hint={t('holds.form.expiresInHint')}>
              <Select
                id="newHoldExpiry"
                value={expiresIn}
                onChange={(event) => setExpiresIn(Number(event.target.value))}
              >
                {EXPIRIES.map((expiry) => (
                  <option key={expiry.seconds} value={expiry.seconds}>
                    {t(`holds.form.expiries.${expiry.key}`)}
                  </option>
                ))}
              </Select>
            </Field>
          </div>
          <Field
            label={t('holds.form.description')}
            htmlFor="newHoldDescription"
            hint={t('holds.form.descriptionHint')}
          >
            <Input
              id="newHoldDescription"
              required
              maxLength={200}
              value={description}
              onChange={(event) => setDescription(event.target.value)}
            />
          </Field>
          {create.isError && <ErrorState of={create} />}
          <div className="flex items-center gap-3">
            <Button type="submit" disabled={!ready || create.isPending}>
              {create.isPending ? t('holds.form.submitting') : t('holds.form.submit')}
            </Button>
            <Button variant="ghost" onClick={onCancel}>
              {t('common.cancel')}
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}
