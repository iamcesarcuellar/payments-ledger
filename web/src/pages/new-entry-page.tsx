import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { AccountPicker, type PickedAccount } from '@/components/account-picker'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { useIdempotencyKey } from '@/lib/idempotency'
import { minorUnitsOf, parseAmount, toJsonAmount } from '@/lib/money'
import { queryKeys, useAccounts, useCurrencies } from '@/lib/queries'
import { SIDES, type Entry, type Organization, type Side } from '@/lib/types'

const MIN_LINES = 2
const MAX_LINES = 100

interface DraftLine {
  key: number
  account: PickedAccount | null
  side: Side
  amount: string
}

interface LineBody {
  accountId: string
  side: Side
  amount: number
  currency: string
}

export function NewEntryPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <NewEntryForm key={active.id} organization={active} />
}

/**
 * A manual entry: lines are added and removed, accounts are searched in the chart and among wallets,
 * and the totals per currency follow every keystroke. Amounts are typed in major units and kept as
 * BigInt minor units; nothing is sent until every currency balances.
 */
function NewEntryForm({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const currencies = useCurrencies(organization.id)
  // The same read as the lines' account pickers: one request, whose state the form shows.
  const chart = useAccounts(organization.id)
  const idempotency = useIdempotencyKey()
  const [description, setDescription] = useState('')
  const [nextKey, setNextKey] = useState(3)
  const [lines, setLines] = useState<DraftLine[]>([
    { key: 1, account: null, side: 'debit', amount: '' },
    { key: 2, account: null, side: 'credit', amount: '' },
  ])
  const canRecord = organization.permissions.includes('entries.record')

  const create = useMutation({
    mutationFn: (body: { description: string; lines: LineBody[] }) =>
      api<Entry>('/entries', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor(body),
      }),
    onSuccess: async (entry) => {
      idempotency.renew()
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.entries(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
      ])
      void navigate(`/entries/${entry.id}`)
    },
  })

  const parsed = lines.map((line) => {
    const minorUnits = line.account === null ? 2 : minorUnitsOf(currencies.data?.items, line.account.currency)
    return { line, minor: line.amount.trim() === '' ? null : parseAmount(line.amount, minorUnits) }
  })
  const totals = new Map<string, { debits: bigint; credits: bigint }>()
  for (const { line, minor } of parsed) {
    if (line.account === null || minor === null) continue
    const total = totals.get(line.account.currency) ?? { debits: 0n, credits: 0n }
    if (line.side === 'debit') total.debits += minor
    else total.credits += minor
    totals.set(line.account.currency, total)
  }
  const complete = parsed.every(({ line, minor }) => line.account !== null && minor !== null)
  const balanced = totals.size > 0 && [...totals.values()].every((total) => total.debits === total.credits)
  const ready = canRecord && description.trim() !== '' && lines.length >= MIN_LINES && complete && balanced

  const change = (key: number, patch: Partial<DraftLine>) =>
    setLines((current) => current.map((line) => (line.key === key ? { ...line, ...patch } : line)))

  const submit = () => {
    const body = {
      description: description.trim(),
      lines: parsed.map(({ line, minor }) => ({
        accountId: line.account?.id ?? '',
        side: line.side,
        amount: toJsonAmount(minor ?? 0n),
        currency: line.account?.currency ?? '',
      })),
    }
    create.mutate(body)
  }

  return (
    <div>
      <Link to="/entries" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
        <ArrowLeft className="size-4" aria-hidden />
        {t('entry.back')}
      </Link>
      <div className="mt-4">
        <PageHeader title={t('newEntry.title')} description={t('newEntry.subtitle')} />
      </div>
      <form
        className="mt-8 flex flex-col gap-6"
        onSubmit={(event) => {
          event.preventDefault()
          if (ready) submit()
        }}
      >
        <Card>
          <CardBody>
            <Field label={t('newEntry.description')} htmlFor="entryDescription" hint={t('newEntry.descriptionHint')}>
              <Input
                id="entryDescription"
                required
                maxLength={200}
                value={description}
                onChange={(event) => setDescription(event.target.value)}
              />
            </Field>
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('newEntry.lines')} description={t('newEntry.linesHint')} />
          <CardBody className="flex flex-col gap-4">
            {/* The lines' accounts come from the chart: while it loads, or when it cannot be read, the form says so. */}
            {chart.isPending && <LoadingState />}
            {chart.isError && <ErrorState of={chart} />}
            {parsed.map(({ line, minor }, index) => {
              const invalid = line.amount.trim() !== '' && minor === null
              return (
                // On a narrow screen the account takes a row of its own, and its side, amount and removal the next one.
                <div
                  key={line.key}
                  className="grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] items-end gap-3 sm:grid-cols-[minmax(0,1fr)_8rem_11rem_auto]"
                >
                  <div className="col-span-3 sm:col-span-1">
                    <Field label={t('newEntry.account', { number: index + 1 })} htmlFor={`lineAccount${line.key}`}>
                      <AccountPicker
                        organizationId={organization.id}
                        id={`lineAccount${line.key}`}
                        label={t('newEntry.account', { number: index + 1 })}
                        value={line.account}
                        onChange={(account) => change(line.key, { account })}
                      />
                    </Field>
                  </div>
                  <Field label={t('newEntry.side')} htmlFor={`lineSide${line.key}`}>
                    <Select
                      id={`lineSide${line.key}`}
                      value={line.side}
                      onChange={(event) => change(line.key, { side: event.target.value as Side })}
                    >
                      {SIDES.map((side) => (
                        <option key={side} value={side}>
                          {t(`sides.${side}`)}
                        </option>
                      ))}
                    </Select>
                  </Field>
                  <Field
                    label={t('newEntry.amount', { currency: line.account?.currency ?? '' })}
                    htmlFor={`lineAmount${line.key}`}
                  >
                    <Input
                      id={`lineAmount${line.key}`}
                      inputMode="decimal"
                      autoComplete="off"
                      placeholder={t('newEntry.amountPlaceholder')}
                      aria-invalid={invalid}
                      className={cn('text-right tabular-nums', invalid && 'border-red-400')}
                      value={line.amount}
                      onChange={(event) => change(line.key, { amount: event.target.value })}
                    />
                  </Field>
                  <Button
                    variant="ghost"
                    aria-label={t('newEntry.removeLine', { number: index + 1 })}
                    disabled={lines.length <= MIN_LINES}
                    onClick={() => setLines((current) => current.filter((candidate) => candidate.key !== line.key))}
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
                disabled={lines.length >= MAX_LINES}
                onClick={() => {
                  setLines((current) => [...current, { key: nextKey, account: null, side: 'debit', amount: '' }])
                  setNextKey((current) => current + 1)
                }}
              >
                <Plus className="size-4" aria-hidden />
                {t('newEntry.addLine')}
              </Button>
            </div>
            <p className="text-xs text-neutral-500">{t('newEntry.amountHint')}</p>
          </CardBody>
        </Card>
        <Card>
          <CardHeader title={t('newEntry.totals')} />
          <CardBody className="flex flex-col gap-3">
            {totals.size === 0 && <p className="text-sm text-neutral-500">{t('newEntry.noTotals')}</p>}
            {[...totals.entries()]
              .sort(([a], [b]) => a.localeCompare(b))
              .map(([currency, total]) => {
                const difference = total.debits - total.credits
                return (
                  <div
                    key={currency}
                    className="flex flex-wrap items-center gap-x-6 gap-y-1 text-sm"
                    aria-live="polite"
                  >
                    <span className="w-12 font-medium">{currency}</span>
                    <span>
                      {t('newEntry.debits')}{' '}
                      <Money organizationId={organization.id} amount={total.debits} currency={currency} />
                    </span>
                    <span>
                      {t('newEntry.credits')}{' '}
                      <Money organizationId={organization.id} amount={total.credits} currency={currency} />
                    </span>
                    {difference === 0n ? (
                      <span className="font-medium text-emerald-700">{t('newEntry.balanced')}</span>
                    ) : (
                      <span className="font-medium text-red-700">
                        {t('newEntry.unbalanced')}{' '}
                        <Money
                          organizationId={organization.id}
                          amount={difference < 0n ? -difference : difference}
                          currency={currency}
                        />
                      </span>
                    )}
                  </div>
                )
              })}
          </CardBody>
        </Card>
        {create.isError && <ErrorState of={create} />}
        <div className="flex items-center gap-3">
          <Button type="submit" disabled={!ready || create.isPending}>
            {create.isPending ? t('newEntry.submitting') : t('newEntry.submit')}
          </Button>
          <Link to="/entries" className="text-sm text-neutral-600 hover:underline">
            {t('common.cancel')}
          </Link>
        </div>
      </form>
    </div>
  )
}
