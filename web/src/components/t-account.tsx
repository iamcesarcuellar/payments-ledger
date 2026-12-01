import { ArrowDown, ArrowUp, CheckCircle2, Minus, XCircle } from 'lucide-react'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Money } from '@/components/money'
import { lineAccountName } from '@/lib/accounts'
import type { BalanceCheck, NormalSide, Organization, TAccount, TLine } from '@/lib/types'

/**
 * T accounts (ADR 118): one T per account, debits on the left and credits on the right, each side's total, the account's
 * normal side and whether the lines raise or lower it. Every figure comes from the API as an integer of the currency's
 * minor unit; the panel only formats them, it adds nothing.
 */
export function TAccountGrid({
  organization,
  accounts,
  linkEntries = false,
}: {
  organization: Organization
  accounts: TAccount[]
  linkEntries?: boolean
}) {
  return (
    <ul className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,18rem),1fr))] gap-4">
      {accounts.map((account) => (
        <li key={`${account.account.id}/${account.currency}`} className="min-w-0">
          <TAccountCard organization={organization} account={account} linkEntries={linkEntries} />
        </li>
      ))}
    </ul>
  )
}

export function TAccountCard({
  organization,
  account,
  linkEntries,
}: {
  organization: Organization
  account: TAccount
  linkEntries: boolean
}) {
  const { t } = useTranslation()
  const name =
    account.account.code === null
      ? account.account.id
      : `${account.account.code} ${lineAccountName(t, account.account)}`
  return (
    <TFrame
      title={
        <Link
          to={`/accounts/${account.account.id}`}
          className="font-medium break-words text-accent-700 hover:underline"
        >
          {name}
        </Link>
      }
      subtitle={
        <>
          {account.normalSide !== null && (
            <span>{t('tAccount.normalSide', { side: t(`tAccount.sides.${account.normalSide}`) })}</span>
          )}
          {account.effect !== null && <Effect effect={account.effect} />}
        </>
      }
      left={account.debits.map((line) => (
        <TRow
          key={`${line.entryId}/${String(line.number)}`}
          organization={organization}
          line={line}
          currency={account.currency}
          link={linkEntries}
        />
      ))}
      right={account.credits.map((line) => (
        <TRow
          key={`${line.entryId}/${String(line.number)}`}
          organization={organization}
          line={line}
          currency={account.currency}
          link={linkEntries}
        />
      ))}
      leftTotal={<Money organizationId={organization.id} amount={account.totalDebits} currency={account.currency} />}
      rightTotal={<Money organizationId={organization.id} amount={account.totalCredits} currency={account.currency} />}
    />
  )
}

/** An account in a period as a T: its opening balance on its side, its movements, the totals and the closing balance. */
export function StatementT({
  organization,
  currency,
  normalSide,
  opening,
  closing,
  debits,
  credits,
  lines,
}: {
  organization: Organization
  currency: string
  normalSide: NormalSide
  opening: number
  closing: number
  debits: number
  credits: number
  lines: { entryId: string; lineNumber: number; side: 'debit' | 'credit'; amount: number }[]
}) {
  const { t } = useTranslation()
  const money = (amount: number) => <Money organizationId={organization.id} amount={amount} currency={currency} />
  const balanceRow = (label: string, amount: number) => (
    <div className="flex flex-wrap items-baseline justify-between gap-x-2 border-b border-dashed border-neutral-200 py-1 text-neutral-700">
      <span className="text-xs">{label}</span>
      <span className="ml-auto">{money(amount)}</span>
    </div>
  )
  const side = (which: 'debit' | 'credit') =>
    lines
      .filter((line) => line.side === which)
      .map((line) => (
        <TRow
          key={`${line.entryId}/${String(line.lineNumber)}`}
          organization={organization}
          line={{ entryId: line.entryId, number: line.lineNumber, amount: line.amount }}
          currency={currency}
          link
        />
      ))
  return (
    <TFrame
      title={<span className="font-medium">{t('tAccount.statementTitle')}</span>}
      subtitle={<span>{t('tAccount.normalSide', { side: t(`tAccount.sides.${normalSide}`) })}</span>}
      left={[...(normalSide === 'debit' ? [balanceRow(t('tAccount.opening'), opening)] : []), ...side('debit')]}
      right={[...(normalSide === 'credit' ? [balanceRow(t('tAccount.opening'), opening)] : []), ...side('credit')]}
      leftTotal={money(debits)}
      rightTotal={money(credits)}
      footer={
        <div className="flex flex-wrap items-baseline justify-between gap-2 px-3 py-2 text-sm">
          <span className="text-neutral-700">{t('tAccount.closing', { side: t(`tAccount.sides.${normalSide}`) })}</span>
          <span className="font-semibold">{money(closing)}</span>
        </div>
      }
      totalsNote={t('tAccount.periodTotals')}
    />
  )
}

/** Debits equal credits, currency by currency, said in words and with an icon. */
export function BalanceChecks({ organization, checks }: { organization: Organization; checks: BalanceCheck[] }) {
  const { t } = useTranslation()
  return (
    <ul className="flex flex-col gap-1.5 text-sm">
      {checks.map((check) => (
        <li key={check.currency} className="flex flex-wrap items-center gap-2">
          {check.balanced ? (
            <CheckCircle2 className="size-4 shrink-0 text-emerald-700" aria-hidden />
          ) : (
            <XCircle className="size-4 shrink-0 text-red-700" aria-hidden />
          )}
          <span className="font-medium">{check.balanced ? t('tAccount.balanced') : t('tAccount.unbalanced')}</span>
          <span className="text-neutral-700">
            {t('tAccount.checkIn', { currency: check.currency })}{' '}
            <Money organizationId={organization.id} amount={check.debits} currency={check.currency} />{' '}
            {check.balanced ? '=' : '≠'}{' '}
            <Money organizationId={organization.id} amount={check.credits} currency={check.currency} />
          </span>
        </li>
      ))}
    </ul>
  )
}

function Effect({ effect }: { effect: 'increase' | 'decrease' | 'none' }) {
  const { t } = useTranslation()
  const Icon = effect === 'increase' ? ArrowUp : effect === 'decrease' ? ArrowDown : Minus
  return (
    <span className="inline-flex items-center gap-1">
      <Icon className="size-3.5" aria-hidden />
      {t(`tAccount.effects.${effect}`)}
    </span>
  )
}

function TRow({
  organization,
  line,
  currency,
  link,
}: {
  organization: Organization
  line: TLine
  currency: string
  link: boolean
}) {
  const { t } = useTranslation()
  return (
    // In a narrow column the amount goes under its label, still on the right, instead of out of the column.
    <div className="flex flex-wrap items-baseline justify-between gap-x-2 py-1">
      {link ? (
        <Link to={`/entries/${line.entryId}`} className="text-xs text-accent-700 hover:underline">
          {t('tAccount.line', { number: line.number })}
        </Link>
      ) : (
        <span className="text-xs text-neutral-600">{t('tAccount.line', { number: line.number })}</span>
      )}
      <span className="ml-auto">
        <Money organizationId={organization.id} amount={line.amount} currency={currency} />
      </span>
    </div>
  )
}

/** The drawing of a T: a title, the two sides under their headings with a line between them, and each side's total. */
function TFrame({
  title,
  subtitle,
  left,
  right,
  leftTotal,
  rightTotal,
  footer,
  totalsNote,
}: {
  title: ReactNode
  subtitle: ReactNode
  left: ReactNode[]
  right: ReactNode[]
  leftTotal: ReactNode
  rightTotal: ReactNode
  footer?: ReactNode
  totalsNote?: string
}) {
  const { t } = useTranslation()
  return (
    <figure className="rounded-md border border-neutral-200 bg-white">
      <figcaption className="border-b-2 border-neutral-800 px-3 py-2 text-sm">
        <div className="min-w-0">{title}</div>
        <div className="mt-0.5 flex flex-wrap gap-x-3 gap-y-1 text-xs text-neutral-600">{subtitle}</div>
      </figcaption>
      <div className="grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)] text-sm">
        <div className="min-w-0 border-r-2 border-neutral-800 px-3 py-2">
          <p className="pb-1 text-xs font-medium text-neutral-600">{t('tAccount.debits')}</p>
          {left.length === 0 ? <p className="py-1 text-xs text-neutral-500">{t('tAccount.nothing')}</p> : left}
        </div>
        <div className="min-w-0 px-3 py-2">
          <p className="pb-1 text-xs font-medium text-neutral-600">{t('tAccount.credits')}</p>
          {right.length === 0 ? <p className="py-1 text-xs text-neutral-500">{t('tAccount.nothing')}</p> : right}
        </div>
        <div className="flex flex-wrap items-baseline justify-between gap-x-2 border-t border-r-2 border-neutral-200 border-r-neutral-800 px-3 py-1.5 font-medium">
          <span className="text-xs text-neutral-600">{totalsNote ?? t('tAccount.total')}</span>
          <span className="ml-auto">{leftTotal}</span>
        </div>
        <div className="flex flex-wrap items-baseline justify-between gap-x-2 border-t border-neutral-200 px-3 py-1.5 font-medium">
          <span className="text-xs text-neutral-600">{totalsNote ?? t('tAccount.total')}</span>
          <span className="ml-auto">{rightTotal}</span>
        </div>
      </div>
      {footer !== undefined && <div className="border-t border-neutral-200">{footer}</div>}
    </figure>
  )
}
