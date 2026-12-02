import * as DropdownMenu from '@radix-ui/react-dropdown-menu'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/states'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ChevronDown, ChevronRight, Ellipsis, Plus } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { HeldAndAvailable } from '@/components/held-and-available'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { StatusBadge } from '@/components/status-badge'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { menuContentClass, menuItemClass } from '@/components/ui/menu'
import { accountName, buildTree, WALLET_GROUP_PURPOSES, type AccountNode } from '@/lib/accounts'
import { api } from '@/lib/api'
import { handler } from '@/lib/handler'
import { problemMessage } from '@/lib/problems'
import { queryKeys, useAccounts } from '@/lib/queries'
import type { Account, Organization } from '@/lib/types'
import { NewAccountForm } from './new-account-form'

/**
 * The chart of accounts as a tree, with the balance of each posting account and the totals of each group. Each posting
 * account opens its own page, with its movements.
 */
export function AccountsPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Chart key={active.id} organization={active} />
}

interface Row {
  node: AccountNode
  depth: number
}

function visibleRows(nodes: AccountNode[], collapsed: ReadonlySet<string>, depth = 0): Row[] {
  return nodes.flatMap((node) => [
    { node, depth },
    ...(collapsed.has(node.account.id) ? [] : visibleRows(node.children, collapsed, depth + 1)),
  ])
}

function Chart({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const accounts = useAccounts(organization.id)
  const canManage = organization.permissions.includes('accounts.manage')
  const [creating, setCreating] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(new Set())
  const rows = useMemo(
    () => (accounts.data === undefined ? [] : visibleRows(buildTree(accounts.data.items), collapsed)),
    [accounts.data, collapsed],
  )

  const toggle = (accountId: string) =>
    setCollapsed((current) => {
      const next = new Set(current)
      if (next.has(accountId)) {
        next.delete(accountId)
      } else {
        next.add(accountId)
      }
      return next
    })

  return (
    <div>
      <div className="flex items-start justify-between gap-4">
        <PageHeader
          title={t('accounts.title')}
          description={t('accounts.description', { organization: organization.name })}
        />
        {canManage && !creating && accounts.isSuccess && (
          <Button
            onClick={() => {
              setCreating(true)
              setNotice(null)
            }}
          >
            <Plus className="size-4" aria-hidden />
            {t('accounts.new')}
          </Button>
        )}
      </div>
      <div className="mt-8 flex flex-col gap-6">
        {notice !== null && <Alert tone="success">{notice}</Alert>}
        {creating && accounts.isSuccess && (
          <NewAccountForm
            organization={organization}
            accounts={accounts.data.items}
            onCancel={() => setCreating(false)}
            onCreated={(account) => {
              setCreating(false)
              setNotice(t('accounts.form.created', { code: account.code }))
            }}
          />
        )}
        {accounts.isPending && <LoadingState />}
        {accounts.isError && <ErrorState of={accounts} />}
        {accounts.isSuccess && rows.length === 0 && <EmptyState>{t('accounts.empty')}</EmptyState>}
        {rows.length > 0 && (
          <Card>
            <DataTable label={t('accounts.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('accounts.columns.code')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('accounts.columns.name')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('accounts.columns.type')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('accounts.columns.currency')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('accounts.columns.constraint')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('accounts.columns.system')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('accounts.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('accounts.columns.balance')}
                  </th>
                  {canManage && (
                    <th scope="col" className="py-2 pr-6 font-medium">
                      <span className="sr-only">{t('accounts.columns.actions')}</span>
                    </th>
                  )}
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {rows.map(({ node, depth }) => (
                  <AccountRow
                    key={node.account.id}
                    organization={organization}
                    account={node.account}
                    depth={depth}
                    hasChildren={node.children.length > 0}
                    expanded={!collapsed.has(node.account.id)}
                    onToggle={() => toggle(node.account.id)}
                    canManage={canManage}
                  />
                ))}
              </tbody>
            </DataTable>
          </Card>
        )}
      </div>
    </div>
  )
}

function AccountRow({
  organization,
  account,
  depth,
  hasChildren,
  expanded,
  onToggle,
  canManage,
}: {
  organization: Organization
  account: Account
  depth: number
  hasChildren: boolean
  expanded: boolean
  onToggle: () => void
  canManage: boolean
}) {
  const { t } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const [renaming, setRenaming] = useState(false)
  const [name, setName] = useState(account.name)
  const shownName = accountName(t, account)
  const editable = canManage && account.origin === 'custom'
  const organizationId = organization.id

  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organizationId) })
  const rename = useMutation({
    mutationFn: (body: { name: string }) =>
      api<Account>(`/accounts/${account.id}`, { method: 'PATCH', body, organizationId }),
    onSuccess: async () => {
      setRenaming(false)
      await refresh()
    },
  })
  const close = useMutation({
    mutationFn: () => api<Account>(`/accounts/${account.id}/close`, { method: 'POST', organizationId }),
    onSettled: refresh,
  })
  const reopen = useMutation({
    mutationFn: () => api<Account>(`/accounts/${account.id}/reopen`, { method: 'POST', organizationId }),
    onSettled: refresh,
  })
  const error = rename.error ?? close.error ?? reopen.error
  const busy = rename.isPending || close.isPending || reopen.isPending

  return (
    <tr className={account.status === 'closed' ? 'text-neutral-500' : undefined}>
      <td className="py-2.5 pr-4 pl-6 whitespace-nowrap">
        <div className="flex items-center gap-1" style={{ paddingLeft: `${depth * 1.25}rem` }}>
          {hasChildren ? (
            <button
              type="button"
              onClick={onToggle}
              aria-expanded={expanded}
              aria-label={t(expanded ? 'accounts.collapse' : 'accounts.expand', { name: shownName })}
              className="rounded p-0.5 text-neutral-500 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-accent-600"
            >
              {expanded ? (
                <ChevronDown className="size-4" aria-hidden />
              ) : (
                <ChevronRight className="size-4" aria-hidden />
              )}
            </button>
          ) : (
            <span className="inline-block size-5" aria-hidden />
          )}
          <span className="font-mono text-xs">{account.code}</span>
        </div>
      </td>
      <td className="py-2.5 pr-4">
        {renaming ? (
          <form
            className="flex items-center gap-2"
            onSubmit={(event) => {
              event.preventDefault()
              rename.mutate({ name })
            }}
          >
            <Input
              aria-label={t('accounts.renameLabel', { code: account.code })}
              className="h-8 min-w-48"
              required
              maxLength={120}
              value={name}
              onChange={(event) => setName(event.target.value)}
              autoFocus
            />
            <Button type="submit" size="sm" variant="secondary" disabled={busy || name.trim() === ''}>
              {rename.isPending ? t('common.saving') : t('common.save')}
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setRenaming(false)}>
              {t('common.cancel')}
            </Button>
          </form>
        ) : account.kind === 'group' ? (
          <div className="font-medium text-neutral-900">{shownName}</div>
        ) : (
          <Link to={`/accounts/${account.id}`} className="text-accent-700 hover:underline">
            {shownName}
          </Link>
        )}
        {account.purpose !== null && WALLET_GROUP_PURPOSES.includes(account.purpose) && (
          <div className="text-xs text-neutral-500">{t('accounts.walletGroupHint')}</div>
        )}
        {error !== null && (
          <p role="alert" className="mt-1 text-xs text-red-700">
            {problemMessage(t, error)}
          </p>
        )}
      </td>
      <td className="py-2.5 pr-4 whitespace-nowrap">
        {t(`accountTypes.${account.type}`)}
        <span className="ml-1.5 text-xs text-neutral-500">{t(`accountKinds.${account.kind}`)}</span>
      </td>
      <td className="py-2.5 pr-4">{account.currency}</td>
      <td className="py-2.5 pr-4">
        {account.kind === 'posting' && t(`balanceConstraints.${account.balanceConstraint}`)}
      </td>
      <td className="py-2.5 pr-4">{account.origin === 'system' && <Badge>{t('accounts.systemBadge')}</Badge>}</td>
      <td className="py-2.5 pr-4">
        <StatusBadge status={account.status} />
      </td>
      <td className={account.kind === 'group' ? 'py-2.5 pr-4 text-right font-medium' : 'py-2.5 pr-4 text-right'}>
        {account.balance !== null && account.currency !== null && (
          <>
            <Money organizationId={organizationId} amount={account.balance.balance} currency={account.currency} />
            {account.balanceConstraint === 'non_negative' && (
              <HeldAndAvailable
                organizationId={organizationId}
                held={account.balance.held}
                available={account.balance.available}
                currency={account.currency}
              />
            )}
          </>
        )}
        {account.totals?.map((total) => (
          <div key={total.currency}>
            <Money organizationId={organizationId} amount={total.balance} currency={total.currency} />
            {total.held > 0 && (
              <HeldAndAvailable
                organizationId={organizationId}
                held={total.held}
                available={total.available}
                currency={total.currency}
              />
            )}
          </div>
        ))}
      </td>
      {canManage && (
        <td className="py-2.5 pr-6 text-right">
          {editable && !renaming && (
            // Not modal: a modal menu locks the page's scroll with a style element it writes into the page, which the
            // content security policy refuses (ADR 163).
            <DropdownMenu.Root modal={false}>
              <DropdownMenu.Trigger asChild>
                <Button
                  size="sm"
                  variant="ghost"
                  aria-label={t('accounts.actionsFor', { name: shownName })}
                  disabled={busy}
                >
                  <Ellipsis className="size-4" aria-hidden />
                </Button>
              </DropdownMenu.Trigger>
              <DropdownMenu.Portal>
                <DropdownMenu.Content align="end" sideOffset={4} className={menuContentClass}>
                  <DropdownMenu.Item
                    className={menuItemClass}
                    onSelect={() => {
                      setName(account.name)
                      setRenaming(true)
                    }}
                  >
                    {t('accounts.rename')}
                  </DropdownMenu.Item>
                  {account.status === 'active' ? (
                    <DropdownMenu.Item
                      className={menuItemClass}
                      onSelect={handler(async () => {
                        if (await confirm(t('accounts.closeConfirm', { code: account.code, name: shownName }))) {
                          close.mutate()
                        }
                      })}
                    >
                      {t('accounts.close')}
                    </DropdownMenu.Item>
                  ) : (
                    <DropdownMenu.Item className={menuItemClass} onSelect={() => reopen.mutate()}>
                      {t('accounts.reopen')}
                    </DropdownMenu.Item>
                  )}
                </DropdownMenu.Content>
              </DropdownMenu.Portal>
            </DropdownMenu.Root>
          )}
        </td>
      )}
    </tr>
  )
}
