import { X } from 'lucide-react'
import { useEffect, useId, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Input } from '@/components/ui/input'
import { accountName } from '@/lib/accounts'
import { cn } from '@/lib/cn'
import { problemMessage } from '@/lib/problems'
import { useAccounts, useWalletSearch } from '@/lib/queries'

/** An account an entry can name: a posting account of the chart, or a wallet's account. */
export interface PickedAccount {
  id: string
  code: string
  name: string
  currency: string
  wallet: boolean
}

const SEARCH_DELAY_MS = 300
const MAX_CHART_OPTIONS = 8
const NONE: readonly string[] = []

/**
 * A searchable list of the active posting accounts of the chart and of active wallets, found by code,
 * name or holder reference. Arrow keys move through the options, Enter picks one, Escape closes it.
 * `currency` keeps the accounts of one currency, `holdable` those that may not go negative (the ones
 * that take holds; every wallet does), and `excluded` leaves some accounts out.
 */
export function AccountPicker({
  organizationId,
  id,
  label,
  value,
  onChange,
  currency = '',
  holdable = false,
  excluded = NONE,
}: {
  organizationId: string
  id: string
  label: string
  value: PickedAccount | null
  onChange: (account: PickedAccount | null) => void
  currency?: string
  holdable?: boolean
  excluded?: readonly string[]
}) {
  const { t } = useTranslation()
  const listId = useId()
  const [text, setText] = useState('')
  const [search, setSearch] = useState('')
  const [open, setOpen] = useState(false)
  const [highlighted, setHighlighted] = useState(0)
  const chart = useAccounts(organizationId)
  const wallets = useWalletSearch(organizationId, search, currency)

  useEffect(() => {
    const timer = window.setTimeout(() => setSearch(text), SEARCH_DELAY_MS)
    return () => window.clearTimeout(timer)
  }, [text])

  const options = useMemo<PickedAccount[]>(() => {
    const needle = text.trim().toLowerCase()
    const fromChart = (chart.data?.items ?? [])
      .filter((account) => account.kind === 'posting' && account.status === 'active' && account.currency !== null)
      .filter((account) => currency === '' || account.currency === currency)
      .filter((account) => !holdable || account.balanceConstraint === 'non_negative')
      .filter((account) => !excluded.includes(account.id))
      .map((account) => ({
        id: account.id,
        code: account.code,
        name: accountName(t, account),
        currency: account.currency ?? '',
        wallet: false,
      }))
      .filter(
        (account) =>
          needle === '' || account.code.toLowerCase().includes(needle) || account.name.toLowerCase().includes(needle),
      )
      .slice(0, MAX_CHART_OPTIONS)
    const fromWallets =
      search.trim() === ''
        ? []
        : (wallets.data?.items ?? [])
            .filter((wallet) => !excluded.includes(wallet.account.id))
            .map((wallet) => ({
              id: wallet.account.id,
              code: wallet.account.code,
              name: t('accountPicker.walletName', {
                name: wallet.holder.name,
                reference: wallet.holder.externalReference,
              }),
              currency: wallet.currency,
              wallet: true,
            }))
    return [...fromChart, ...fromWallets]
  }, [chart.data, wallets.data, text, search, t, currency, holdable, excluded])

  const pick = (account: PickedAccount) => {
    onChange(account)
    setText('')
    setOpen(false)
  }

  if (value !== null) {
    return (
      <div className="flex h-9 items-center justify-between gap-2 rounded-md border border-neutral-300 bg-neutral-50 px-3 text-sm">
        <span className="min-w-0 truncate" id={id}>
          <span className="mr-1.5 font-mono text-xs">{value.code}</span>
          {value.name}
          <span className="ml-1.5 text-xs text-neutral-500">{value.currency}</span>
        </span>
        <button
          type="button"
          aria-label={t('accountPicker.clear', { label })}
          className="rounded p-0.5 text-neutral-500 hover:bg-neutral-200 focus-visible:outline-2 focus-visible:outline-accent-600"
          onClick={() => onChange(null)}
        >
          <X className="size-4" aria-hidden />
        </button>
      </div>
    )
  }

  const active = options[highlighted]
  return (
    <div className="relative">
      <Input
        id={id}
        role="combobox"
        aria-expanded={open}
        aria-controls={listId}
        aria-autocomplete="list"
        aria-activedescendant={open && active !== undefined ? `${listId}-${active.id}` : undefined}
        placeholder={t('accountPicker.placeholder')}
        value={text}
        maxLength={100}
        onChange={(event) => {
          setText(event.target.value)
          setOpen(true)
          setHighlighted(0)
        }}
        onFocus={() => setOpen(true)}
        onBlur={() => window.setTimeout(() => setOpen(false), 150)}
        onKeyDown={(event) => {
          if (event.key === 'ArrowDown') {
            event.preventDefault()
            setOpen(true)
            setHighlighted((current) => Math.min(current + 1, Math.max(options.length - 1, 0)))
          } else if (event.key === 'ArrowUp') {
            event.preventDefault()
            setHighlighted((current) => Math.max(current - 1, 0))
          } else if (event.key === 'Enter' && open && active !== undefined) {
            event.preventDefault()
            pick(active)
          } else if (event.key === 'Escape') {
            setOpen(false)
          }
        }}
      />
      {open && (
        <ul
          id={listId}
          role="listbox"
          aria-label={label}
          className="absolute z-20 mt-1 max-h-72 w-full overflow-y-auto rounded-md border border-neutral-200 bg-white py-1 text-sm shadow-lg"
        >
          {/* Nothing to offer is said for what it is: still loading, a read that failed, or no account that matches. */}
          {options.length === 0 && (
            <li className="px-3 py-2 text-neutral-500">
              {chart.isPending
                ? t('states.loading')
                : chart.isError || wallets.isError
                  ? problemMessage(t, chart.error ?? wallets.error)
                  : t('accountPicker.noMatch')}
            </li>
          )}
          {options.map((option, index) => (
            <li
              key={option.id}
              id={`${listId}-${option.id}`}
              role="option"
              aria-selected={index === highlighted}
              className={cn(
                'flex cursor-default items-baseline gap-2 px-3 py-1.5',
                index === highlighted && 'bg-neutral-100',
              )}
              onMouseEnter={() => setHighlighted(index)}
              onMouseDown={(event) => {
                event.preventDefault()
                pick(option)
              }}
            >
              <span className="font-mono text-xs text-neutral-600">{option.code}</span>
              <span className="min-w-0 flex-1 truncate">{option.name}</span>
              <span className="text-xs text-neutral-500">
                {t(option.wallet ? 'accountPicker.walletOption' : 'accountPicker.chartOption', {
                  currency: option.currency,
                })}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
