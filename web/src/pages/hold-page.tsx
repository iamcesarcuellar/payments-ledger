import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { AccountPicker, type PickedAccount } from '@/components/account-picker'
import { DetailList } from '@/components/detail-list'
import { Identifier } from '@/components/identifier'
import { OperationTrail } from '@/components/operation-trail'
import { HoldStatusBadge } from '@/components/hold-status-badge'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { lineAccountName } from '@/lib/accounts'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { minorUnitsOf, parseAmount, toJsonAmount, toMinor } from '@/lib/money'
import { useNow } from '@/lib/now'
import { queryKeys, useCurrencies, useHold, useMembers } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import type { Hold, Organization } from '@/lib/types'

/** One line of a capture's entry takes the money out of the held account, so a capture has at most 99 destinations. */
const MAX_DESTINATIONS = 99

/**
 * One hold: its status, its amounts, its account and expiry, the capture's entry, and the actions on it. A hold
 * that comes from an operation (a payment's release schedule, a return's money) is resolved by that operation or
 * released by the worker at its expiry, never by hand, so it shows no actions.
 */
export function HoldPage() {
  const { holdId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <HoldDetail key={`${active.id}/${holdId}`} organization={active} holdId={holdId} />
}

/** What a hold changes: the hold itself, the balances it holds and moves, and the entries a capture adds. */
function useRefresh(organizationId: string) {
  const queryClient = useQueryClient()
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.holds(organizationId) }),
      queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organizationId) }),
      queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organizationId) }),
      queryClient.invalidateQueries({ queryKey: queryKeys.entries(organizationId) }),
    ])
}

function HoldDetail({ organization, holdId }: { organization: Organization; holdId: string }) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const hold = useHold(organization.id, holdId)
  const members = useMembers(organization.id)
  const refresh = useRefresh(organization.id)
  const canManage = organization.permissions.includes('holds.manage')
  const [capturing, setCapturing] = useState(false)
  const now = useNow()

  const release = useMutation({
    mutationFn: () =>
      api<Hold>(`/holds/${encodeURIComponent(holdId)}/release`, { method: 'POST', organizationId: organization.id }),
    onSettled: refresh,
  })

  const back = (
    <Link to="/holds" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('hold.back')}
    </Link>
  )

  if (hold.isPending) {
    return <LoadingState />
  }
  if (hold.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={hold} />
      </div>
    )
  }

  const data = hold.data
  const active = data.status === 'active'
  const due = active && Date.parse(data.expiresAt) <= now
  const byHand = canManage && data.origin === null
  const memberName = (userId: string) => actorName(t, members.data?.items, userId)
  const accountLink =
    data.account.walletId !== null ? `/wallets/${data.account.walletId}` : `/entries?accountId=${data.account.id}`

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={systemText(t, data.description)}
          description={t('hold.subtitle', { date: formatDateTime(data.createdAt, i18n.language) })}
        />
        <div className="flex flex-wrap items-center gap-3">
          <HoldStatusBadge status={data.status} />
          {byHand && active && !due && !capturing && (
            <Button onClick={() => setCapturing(true)}>{t('hold.capture')}</Button>
          )}
          {byHand && active && (
            <Button
              variant="secondary"
              disabled={release.isPending}
              onClick={handler(async () => {
                if (await confirm(t('hold.releaseConfirm', { description: systemText(t, data.description) }))) {
                  release.mutate()
                }
              })}
            >
              {release.isPending ? t('hold.releasing') : t('hold.release')}
            </Button>
          )}
        </div>
      </div>
      {release.isError && (
        <div className="mt-4">
          <ErrorState of={release} />
        </div>
      )}
      {data.origin !== null && (
        <div className="mt-4">
          <Alert>
            {t(
              `hold.originNotes.${data.origin.type === 'incoming_payment' || data.origin.type === 'payment_return' || data.origin.type === 'payment_refund' ? data.origin.type : 'other'}`,
            )}
            {data.origin.type === 'incoming_payment' && (
              <>
                {' '}
                <Link to={`/payments/${data.origin.id}`} className="font-medium underline">
                  {t('hold.openPayment')}
                </Link>
              </>
            )}
          </Alert>
        </div>
      )}
      {due && (
        <div className="mt-4">
          <Alert>{t('hold.dueNote')}</Alert>
        </div>
      )}
      {data.captureEntryId !== null && (
        <div className="mt-4">
          <Alert>
            {t('hold.capturedNote')}{' '}
            <Link to={`/entries/${data.captureEntryId}`} className="font-medium underline">
              {t('hold.openEntry')}
            </Link>
          </Alert>
        </div>
      )}
      <div className="mt-8 flex flex-col gap-6">
        {byHand && capturing && active && (
          <CaptureForm organization={organization} hold={data} onDone={() => setCapturing(false)} refresh={refresh} />
        )}
        <Card>
          <CardHeader title={t('hold.amounts')} description={t('hold.amountsHint')} />
          <CardBody className="flex flex-wrap gap-x-10 gap-y-3">
            <div>
              <div className="text-xs text-neutral-500">{t('hold.held')}</div>
              <Money
                organizationId={organization.id}
                amount={data.amount}
                currency={data.currency}
                className="text-xl font-semibold"
              />
            </div>
            <div>
              <div className="text-xs text-neutral-500">{t('hold.captured')}</div>
              <Money
                organizationId={organization.id}
                amount={data.capturedAmount}
                currency={data.currency}
                className="text-xl font-semibold"
              />
            </div>
            <div>
              <div className="text-xs text-neutral-500">{t('hold.released')}</div>
              <Money
                organizationId={organization.id}
                amount={data.releasedAmount}
                currency={data.currency}
                className="text-xl font-semibold"
              />
            </div>
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('hold.details')} />
          <CardBody>
            <DetailList
              items={[
                {
                  label: t('hold.account'),
                  value: (
                    <Link to={accountLink} className="text-accent-700 hover:underline">
                      <span className="mr-1.5 font-mono text-xs">{data.account.code}</span>
                      {lineAccountName(t, data.account)}
                    </Link>
                  ),
                },
                { label: t('hold.currency'), value: data.currency },
                { label: t('hold.expiresAt'), value: <DateTime value={data.expiresAt} /> },
                { label: t('hold.createdAt'), value: <DateTime value={data.createdAt} /> },
                { label: t('hold.createdBy'), value: memberName(data.createdBy) },
                ...(data.resolvedAt === null
                  ? []
                  : [
                      { label: t('hold.resolvedAt'), value: <DateTime value={data.resolvedAt} /> },
                      {
                        label: t('hold.resolvedBy'),
                        value: data.resolvedBy === null ? t('hold.byWorker') : memberName(data.resolvedBy),
                      },
                    ]),
                { label: t('hold.identifier'), value: <Identifier value={data.id} /> },
              ]}
            />
          </CardBody>
        </Card>
        {data.status === 'captured' && <OperationTrail organization={organization} origins={[`hold:${data.id}`]} />}
      </div>
    </div>
  )
}

interface DraftDestination {
  key: number
  account: PickedAccount | null
  amount: string
}

interface CaptureBody {
  amount?: number
  destinations: { accountId: string; amount: number }[]
}

/**
 * Captures all of the hold or part of it. Destinations are searched in the chart and among wallets, in the
 * hold's currency; with a single destination its amount may stay empty and it receives all that is
 * captured. Nothing is sent until the destinations add up to the captured amount.
 */
function CaptureForm({
  organization,
  hold,
  onDone,
  refresh,
}: {
  organization: Organization
  hold: Hold
  onDone: () => void
  refresh: () => Promise<unknown>
}) {
  const { t } = useTranslation()
  const currencies = useCurrencies(organization.id)
  const idempotency = useIdempotencyKey()
  const minorUnits = minorUnitsOf(currencies.data?.items, hold.currency)
  const [amount, setAmount] = useState('')
  const [nextKey, setNextKey] = useState(2)
  const [destinations, setDestinations] = useState<DraftDestination[]>([{ key: 1, account: null, amount: '' }])

  const held = toMinor(hold.amount)
  const captured = amount.trim() === '' ? held : parseAmount(amount, minorUnits)
  const amountInvalid = amount.trim() !== '' && captured === null
  const exceeds = captured !== null && captured > held
  const parsed = destinations.map((destination) => ({
    destination,
    minor:
      destination.amount.trim() === ''
        ? destinations.length === 1
          ? captured
          : null
        : parseAmount(destination.amount, minorUnits),
  }))
  const total = parsed.reduce((sum, { minor }) => sum + (minor ?? 0n), 0n)
  const complete = parsed.every(({ destination, minor }) => destination.account !== null && minor !== null)
  const ready = captured !== null && !exceeds && complete && total === captured
  const excluded = [hold.account.id, ...destinations.flatMap(({ account }) => (account === null ? [] : [account.id]))]

  const capture = useMutation({
    mutationFn: (body: CaptureBody) =>
      api<Hold>(`/holds/${encodeURIComponent(hold.id)}/capture`, {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor(body),
      }),
    onSuccess: async () => {
      idempotency.renew()
      await refresh()
      onDone()
    },
  })

  const change = (key: number, patch: Partial<DraftDestination>) =>
    setDestinations((current) =>
      current.map((destination) => (destination.key === key ? { ...destination, ...patch } : destination)),
    )

  const submit = () => {
    if (!ready || captured === null) return
    capture.mutate({
      amount: amount.trim() === '' ? undefined : toJsonAmount(captured),
      destinations: parsed.map(({ destination, minor }) => ({
        accountId: destination.account?.id ?? '',
        amount: toJsonAmount(minor ?? 0n),
      })),
    })
  }

  return (
    <Card>
      <CardHeader title={t('hold.captureForm.title')} description={t('hold.captureForm.hint')} />
      <CardBody>
        <form
          className="flex flex-col gap-4"
          onSubmit={(event) => {
            event.preventDefault()
            submit()
          }}
        >
          <div className="max-w-xs">
            <Field
              label={t('hold.captureForm.amount', { currency: hold.currency })}
              htmlFor="captureAmount"
              hint={t('hold.captureForm.amountHint')}
            >
              <Input
                id="captureAmount"
                inputMode="decimal"
                autoComplete="off"
                placeholder={t('holds.form.amountPlaceholder')}
                aria-invalid={amountInvalid || exceeds}
                className={cn('text-right tabular-nums', (amountInvalid || exceeds) && 'border-red-400')}
                value={amount}
                onChange={(event) => setAmount(event.target.value)}
              />
            </Field>
          </div>
          <div className="flex flex-col gap-3">
            <h3 className="text-sm font-medium text-neutral-800">{t('hold.captureForm.destinations')}</h3>
            {parsed.map(({ destination, minor }, index) => {
              const invalid = destination.amount.trim() !== '' && minor === null
              return (
                <div key={destination.key} className="grid grid-cols-[minmax(0,1fr)_11rem_auto] items-end gap-3">
                  <Field
                    label={t('hold.captureForm.destination', { number: index + 1 })}
                    htmlFor={`destinationAccount${destination.key}`}
                  >
                    <AccountPicker
                      organizationId={organization.id}
                      id={`destinationAccount${destination.key}`}
                      label={t('hold.captureForm.destination', { number: index + 1 })}
                      value={destination.account}
                      onChange={(account) => change(destination.key, { account })}
                      currency={hold.currency}
                      excluded={excluded}
                    />
                  </Field>
                  <Field
                    label={t('hold.captureForm.destinationAmount', { currency: hold.currency })}
                    htmlFor={`destinationAmount${destination.key}`}
                  >
                    <Input
                      id={`destinationAmount${destination.key}`}
                      inputMode="decimal"
                      autoComplete="off"
                      placeholder={t('holds.form.amountPlaceholder')}
                      aria-invalid={invalid}
                      className={cn('text-right tabular-nums', invalid && 'border-red-400')}
                      value={destination.amount}
                      onChange={(event) => change(destination.key, { amount: event.target.value })}
                    />
                  </Field>
                  <Button
                    variant="ghost"
                    aria-label={t('hold.captureForm.removeDestination', { number: index + 1 })}
                    disabled={destinations.length <= 1}
                    onClick={() =>
                      setDestinations((current) => current.filter((candidate) => candidate.key !== destination.key))
                    }
                  >
                    <Trash2 className="size-4" aria-hidden />
                  </Button>
                </div>
              )
            })}
            <div>
              <Button
                variant="secondary"
                size="sm"
                disabled={destinations.length >= MAX_DESTINATIONS}
                onClick={() => {
                  setDestinations((current) => [...current, { key: nextKey, account: null, amount: '' }])
                  setNextKey((current) => current + 1)
                }}
              >
                <Plus className="size-4" aria-hidden />
                {t('hold.captureForm.addDestination')}
              </Button>
            </div>
            <p className="text-xs text-neutral-500">{t('hold.captureForm.destinationHint')}</p>
          </div>
          <div className="flex flex-wrap items-center gap-x-6 gap-y-1 text-sm" aria-live="polite">
            <span>
              {t('hold.captureForm.capturing')}{' '}
              <Money organizationId={organization.id} amount={captured ?? 0n} currency={hold.currency} />
            </span>
            <span>
              {t('hold.captureForm.destinationsTotal')}{' '}
              <Money organizationId={organization.id} amount={total} currency={hold.currency} />
            </span>
            {exceeds ? (
              <span className="font-medium text-red-700">{t('hold.captureForm.exceeds')}</span>
            ) : captured !== null && total === captured ? (
              <span className="font-medium text-emerald-700">{t('hold.captureForm.matches')}</span>
            ) : (
              <span className="font-medium text-red-700">{t('hold.captureForm.differs')}</span>
            )}
          </div>
          {capture.isError && <ErrorState of={capture} />}
          <div className="flex items-center gap-3">
            <Button type="submit" disabled={!ready || capture.isPending}>
              {capture.isPending ? t('hold.captureForm.submitting') : t('hold.captureForm.submit')}
            </Button>
            <Button variant="ghost" onClick={onDone}>
              {t('common.cancel')}
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}
