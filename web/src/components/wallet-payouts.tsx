import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Money } from '@/components/money'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { formatDate } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { formatMoney, minorUnitsOf, parseAmount, toJsonAmount, toMinor } from '@/lib/money'
import { bankName } from '@/lib/payouts'
import { queryKeys, useCurrencies, usePayoutBanks, useWalletDestinations } from '@/lib/queries'
import {
  BANK_ACCOUNT_TYPES,
  type BankAccountType,
  type Organization,
  type Payout,
  type PayoutDestination,
  type Wallet,
} from '@/lib/types'

/**
 * The bank accounts the wallet is paid out to. Each copies the holder's name and document when it is added, so a wallet
 * whose holder has no document has none; they are added and deactivated, never edited. Adding and deactivating are for
 * those who request payouts.
 */
export function WalletDestinationsCard({ organization, wallet }: { organization: Organization; wallet: Wallet }) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const destinations = useWalletDestinations(organization.id, wallet.id)
  const canManage = organization.permissions.includes('payouts.request')
  const takesPayouts = wallet.currency === 'COP' && wallet.status === 'active'
  const adding = canManage && takesPayouts && wallet.holder.document !== null
  const banks = usePayoutBanks(organization.id, adding)
  const [bankCode, setBankCode] = useState('')
  const [accountType, setAccountType] = useState<BankAccountType>('savings')
  const [accountNumber, setAccountNumber] = useState('')
  const { keyFor, renew } = useIdempotencyKey()
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: queryKeys.walletDestinations(organization.id, wallet.id) })
  const add = useMutation({
    mutationFn: () => {
      const body = { bankCode: chosenBank, accountType, accountNumber: accountNumber.trim() }
      return api<PayoutDestination>(`/wallets/${encodeURIComponent(wallet.id)}/payout-destinations`, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
        body,
      })
    },
    onSuccess: () => {
      renew()
      setAccountNumber('')
    },
    onSettled: refresh,
  })
  const deactivate = useMutation({
    mutationFn: (destinationId: string) =>
      api<PayoutDestination>(
        `/wallets/${encodeURIComponent(wallet.id)}/payout-destinations/${encodeURIComponent(destinationId)}/deactivate`,
        { method: 'POST', organizationId: organization.id },
      ),
    onSettled: refresh,
  })
  const items = destinations.data?.items ?? []
  const validNumber = /^\d{6,20}$/.test(accountNumber.trim())
  const chosenBank = bankCode !== '' ? bankCode : (banks.data?.items[0]?.code ?? '')

  return (
    <Card>
      <CardHeader title={t('destinations.title')} description={t('destinations.hint')} />
      <CardBody className="flex flex-col gap-4">
        {destinations.isError && <ErrorState of={destinations} />}
        {destinations.isSuccess && items.length === 0 && (
          <p className="text-sm text-neutral-600">{t('destinations.none')}</p>
        )}
        {items.length > 0 && (
          <ul className="divide-y divide-neutral-100 text-sm">
            {items.map((destination) => (
              <li key={destination.id} className="flex flex-wrap items-center justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className="block font-medium">{`${bankName(t, destination)} · ${t(`bankAccountTypes.${destination.accountType}`)}`}</span>
                  <span className="font-mono text-xs text-neutral-600">{destination.accountNumber}</span>
                  <span className="block text-xs text-neutral-500">
                    {t('destinations.addedOn', { date: formatDate(destination.createdAt, i18n.language) })}
                  </span>
                </span>
                <span className="flex items-center gap-2">
                  <Badge
                    className={
                      destination.status === 'active'
                        ? 'border-emerald-200 bg-emerald-50 text-emerald-800'
                        : 'text-neutral-500'
                    }
                  >
                    {t(`destinationStatuses.${destination.status}`)}
                  </Badge>
                  {canManage && destination.status === 'active' && (
                    <Button
                      variant="ghost"
                      size="sm"
                      disabled={deactivate.isPending}
                      onClick={handler(async () => {
                        if (await confirm(t('destinations.deactivateConfirm', { number: destination.accountNumber }))) {
                          deactivate.mutate(destination.id)
                        }
                      })}
                    >
                      {t('destinations.deactivate')}
                    </Button>
                  )}
                </span>
              </li>
            ))}
          </ul>
        )}
        {deactivate.isError && <ErrorState of={deactivate} />}
        {canManage && takesPayouts && wallet.holder.document === null && (
          <Alert>{t('destinations.documentNeeded')}</Alert>
        )}
        {canManage && !takesPayouts && <Alert>{t('destinations.walletTakesNone')}</Alert>}
        {adding && (
          <form
            className="flex flex-wrap items-end gap-3 border-t border-neutral-100 pt-4"
            onSubmit={(event) => {
              event.preventDefault()
              if (chosenBank !== '') {
                add.mutate()
              }
            }}
          >
            <div className="w-56">
              <Field label={t('destinations.bank')} htmlFor="destinationBank">
                <Select id="destinationBank" value={chosenBank} onChange={(event) => setBankCode(event.target.value)}>
                  {(banks.data?.items ?? []).map((bank) => (
                    <option key={bank.code} value={bank.code}>
                      {t('destinations.bankOption', { code: bank.code, name: bank.name })}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            <div className="w-40">
              <Field label={t('destinations.accountType')} htmlFor="destinationType">
                <Select
                  id="destinationType"
                  value={accountType}
                  onChange={(event) => setAccountType(event.target.value as BankAccountType)}
                >
                  {BANK_ACCOUNT_TYPES.map((code) => (
                    <option key={code} value={code}>
                      {t(`bankAccountTypes.${code}`)}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            <div className="w-56">
              <Field
                label={t('destinations.accountNumber')}
                htmlFor="destinationNumber"
                hint={t('destinations.accountNumberHint')}
              >
                <Input
                  id="destinationNumber"
                  inputMode="numeric"
                  autoComplete="off"
                  value={accountNumber}
                  onChange={(event) => setAccountNumber(event.target.value)}
                />
              </Field>
            </div>
            <Button type="submit" disabled={add.isPending || !validNumber || chosenBank === ''}>
              {add.isPending ? t('destinations.adding') : t('destinations.add')}
            </Button>
          </form>
        )}
        {adding && banks.isError && <ErrorState of={banks} />}
        {add.isError && <ErrorState of={add} />}
      </CardBody>
    </Card>
  )
}

/**
 * Requests a payout from the wallet to one of its active destinations, for those who may. The money leaves the wallet at
 * once and waits in payouts in transit until the bank answers; what holds set apart is not available. The idempotency
 * key covers every retry of one request.
 */
export function RequestPayoutCard({ organization, wallet }: { organization: Organization; wallet: Wallet }) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const currencies = useCurrencies(organization.id)
  const minorUnits = minorUnitsOf(currencies.data?.items, wallet.currency)
  const destinations = useWalletDestinations(organization.id, wallet.id)
  const active = (destinations.data?.items ?? []).filter((destination) => destination.status === 'active')
  const [destinationId, setDestinationId] = useState('')
  const [amountText, setAmountText] = useState('')
  const [requested, setRequested] = useState<Payout | null>(null)
  const { keyFor, renew } = useIdempotencyKey()
  const chosen = destinationId !== '' ? destinationId : (active[0]?.id ?? '')
  const amount = parseAmount(amountText, minorUnits)
  const available = wallet.account.balance === null ? null : toMinor(wallet.account.balance.available)
  const request = useMutation({
    mutationFn: () => {
      if (amount === null) {
        throw new Error('no amount')
      }
      const body = { walletId: wallet.id, destinationId: chosen, amount: toJsonAmount(amount) }
      return api<Payout>('/payouts', {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
        body,
      })
    },
    onSuccess: (payout) => {
      renew()
      setRequested(payout)
      setAmountText('')
    },
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.payouts(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.entries(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) }),
      ]),
  })

  return (
    <Card>
      <CardHeader title={t('requestPayout.title')} description={t('requestPayout.hint')} />
      <CardBody className="flex flex-col gap-4">
        {available !== null && (
          <p className="text-sm text-neutral-600">
            {t('requestPayout.available')}{' '}
            <Money
              organizationId={organization.id}
              amount={available}
              currency={wallet.currency}
              className="font-medium text-neutral-900"
            />
          </p>
        )}
        {destinations.isSuccess && active.length === 0 ? (
          <Alert>{t('requestPayout.noDestination')}</Alert>
        ) : (
          <form
            className="flex flex-wrap items-end gap-3"
            onSubmit={handler(async (event) => {
              event.preventDefault()
              if (
                amount !== null &&
                chosen !== '' &&
                (await confirm(
                  t('requestPayout.confirm', {
                    amount: formatMoney(t, i18n.language, amount, wallet.currency, minorUnits),
                  }),
                ))
              ) {
                setRequested(null)
                request.mutate()
              }
            })}
          >
            <div className="min-w-64 flex-1">
              <Field label={t('requestPayout.destination')} htmlFor="payoutDestination">
                <Select
                  id="payoutDestination"
                  value={chosen}
                  onChange={(event) => setDestinationId(event.target.value)}
                >
                  {active.map((destination) => (
                    <option key={destination.id} value={destination.id}>
                      {`${bankName(t, destination)} · ${t(`bankAccountTypes.${destination.accountType}`)} ${destination.accountNumber}`}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            <div className="w-48">
              <Field label={t('requestPayout.amount')} htmlFor="payoutAmount" hint={t('requestPayout.amountHint')}>
                <Input
                  id="payoutAmount"
                  inputMode="decimal"
                  autoComplete="off"
                  value={amountText}
                  onChange={(event) => setAmountText(event.target.value)}
                />
              </Field>
            </div>
            <Button type="submit" disabled={request.isPending || amount === null || chosen === ''}>
              {request.isPending ? t('requestPayout.requesting') : t('requestPayout.submit')}
            </Button>
          </form>
        )}
        {request.isError && <ErrorState of={request} />}
        {requested !== null && (
          <Alert tone="success">
            {t('requestPayout.done', {
              amount: formatMoney(t, i18n.language, requested.amount, requested.currency, minorUnits),
            })}{' '}
            <Link to={`/payouts/${requested.id}`} className="font-medium underline">
              {t('requestPayout.open')}
            </Link>
          </Alert>
        )}
        <Link to={`/payouts?walletId=${wallet.id}`} className="text-sm font-medium text-accent-700 hover:underline">
          {t('requestPayout.walletPayouts')}
        </Link>
      </CardBody>
    </Card>
  )
}
