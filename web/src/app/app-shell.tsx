import * as DropdownMenu from '@radix-ui/react-dropdown-menu'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import {
  ArrowDownToLine,
  ArrowUpFromLine,
  Check,
  ChevronsUpDown,
  CircleUser,
  FileSpreadsheet,
  FlaskConical,
  KeyRound,
  LayoutDashboard,
  ListTree,
  Lock,
  LogOut,
  Percent,
  Plus,
  Scale,
  ScrollText,
  ShieldCheck,
  Users,
  Wallet,
  Webhook,
} from 'lucide-react'
import { useEffect, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { NavLink, Outlet, useNavigate } from 'react-router'
import { menuContentClass, menuItemClass, menuLabelClass, menuSeparatorClass } from '@/components/ui/menu'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import type { Me, Permission, User } from '@/lib/types'
import { useActiveOrganization } from './active-organization'

export function AppShell({ me }: { me: Me }) {
  const { t } = useTranslation()
  const { active } = useActiveOrganization()
  const can = (permission: Permission) => active?.permissions.includes(permission) ?? false

  useEffect(() => {
    document.title = t('app.name')
  }, [t])

  return (
    <div className="flex min-h-screen">
      <aside className="flex w-64 shrink-0 flex-col border-r border-neutral-200 bg-white print:hidden">
        <div className="px-5 pt-5 pb-4 text-sm font-semibold tracking-tight text-neutral-900">{t('app.name')}</div>
        <div className="px-3">
          <OrganizationSwitcher />
        </div>
        <nav aria-label={t('nav.main')} className="mt-5 flex flex-col gap-0.5 px-3">
          <SidebarLink to="/" end icon={<LayoutDashboard className="size-4" aria-hidden />}>
            {t('nav.overview')}
          </SidebarLink>
          {can('accounts.view') && (
            <SidebarLink to="/accounts" icon={<ListTree className="size-4" aria-hidden />}>
              {t('nav.accounts')}
            </SidebarLink>
          )}
          {can('wallets.view') && (
            <SidebarLink to="/wallets" icon={<Wallet className="size-4" aria-hidden />}>
              {t('nav.wallets')}
            </SidebarLink>
          )}
          {can('entries.view') && (
            <SidebarLink to="/entries" icon={<ScrollText className="size-4" aria-hidden />}>
              {t('nav.entries')}
            </SidebarLink>
          )}
          {can('holds.view') && (
            <SidebarLink to="/holds" icon={<Lock className="size-4" aria-hidden />}>
              {t('nav.holds')}
            </SidebarLink>
          )}
          {can('payments.view') && (
            <SidebarLink to="/payments" icon={<ArrowDownToLine className="size-4" aria-hidden />}>
              {t('nav.payments')}
            </SidebarLink>
          )}
          {can('payouts.view') && (
            <SidebarLink to="/payouts" icon={<ArrowUpFromLine className="size-4" aria-hidden />}>
              {t('nav.payouts')}
            </SidebarLink>
          )}
          {can('pricing.view') && (
            <SidebarLink to="/pricing" icon={<Percent className="size-4" aria-hidden />}>
              {t('nav.pricing')}
            </SidebarLink>
          )}
          {can('reconciliation.view') && (
            <SidebarLink to="/reconciliation" icon={<Scale className="size-4" aria-hidden />}>
              {t('nav.reconciliation')}
            </SidebarLink>
          )}
          {can('reports.view') && (
            <SidebarLink to="/reports" icon={<FileSpreadsheet className="size-4" aria-hidden />}>
              {t('nav.reports')}
            </SidebarLink>
          )}
          {can('seals.view') && (
            <SidebarLink to="/seals" icon={<ShieldCheck className="size-4" aria-hidden />}>
              {t('nav.seals')}
            </SidebarLink>
          )}
          {can('webhooks.view') && (
            <SidebarLink to="/webhooks" icon={<Webhook className="size-4" aria-hidden />}>
              {t('nav.webhooks')}
            </SidebarLink>
          )}
          {can('tokens.view') && (
            <SidebarLink to="/tokens" icon={<KeyRound className="size-4" aria-hidden />}>
              {t('nav.tokens')}
            </SidebarLink>
          )}
          <SidebarLink to="/organization" icon={<Users className="size-4" aria-hidden />}>
            {t('nav.organization')}
          </SidebarLink>
          <SidebarLink to="/simulator" icon={<FlaskConical className="size-4" aria-hidden />}>
            {t('nav.simulator')}
          </SidebarLink>
        </nav>
        <div className="mt-auto flex flex-col gap-3 p-3">
          <p className="rounded-md bg-neutral-50 px-3 py-2 text-xs text-neutral-500">{t('demo.badge')}</p>
          <UserMenu user={me.user} />
        </div>
      </aside>
      <main className="min-w-0 flex-1">
        <div className="mx-auto max-w-5xl px-8 py-10 print:max-w-none print:px-0 print:py-0">
          <Outlet />
        </div>
      </main>
    </div>
  )
}

function SidebarLink({ to, end, icon, children }: { to: string; end?: boolean; icon: ReactNode; children: ReactNode }) {
  return (
    <NavLink
      to={to}
      end={end}
      className={({ isActive }) =>
        cn(
          'flex items-center gap-2.5 rounded-md px-3 py-2 text-sm transition-colors',
          isActive ? 'bg-accent-50 font-medium text-accent-700' : 'text-neutral-700 hover:bg-neutral-100',
        )
      }
    >
      {icon}
      {children}
    </NavLink>
  )
}

function OrganizationSwitcher() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { organizations, active, select } = useActiveOrganization()

  return (
    <DropdownMenu.Root>
      <DropdownMenu.Trigger asChild>
        <button
          type="button"
          aria-label={t('organizationSwitcher.label')}
          className="flex w-full items-center justify-between gap-2 rounded-md border border-neutral-200 bg-white px-3 py-2 text-left text-sm hover:bg-neutral-50 focus-visible:outline-2 focus-visible:outline-accent-600"
        >
          <span className="min-w-0">
            <span className="block truncate font-medium text-neutral-900">{active?.name ?? t('organizationSwitcher.none')}</span>
            {active !== undefined && <span className="block text-xs text-neutral-500">{t(`roles.${active.role}`)}</span>}
          </span>
          <ChevronsUpDown className="size-4 shrink-0 text-neutral-400" aria-hidden />
        </button>
      </DropdownMenu.Trigger>
      <DropdownMenu.Portal>
        <DropdownMenu.Content align="start" sideOffset={6} className={menuContentClass}>
          {organizations.map((organization) => (
            <DropdownMenu.Item key={organization.id} className={menuItemClass} onSelect={() => select(organization.id)}>
              <span className="min-w-0 flex-1 truncate">{organization.name}</span>
              {organization.id === active?.id && <Check className="size-4 text-accent-700" aria-hidden />}
            </DropdownMenu.Item>
          ))}
          <DropdownMenu.Separator className={menuSeparatorClass} />
          <DropdownMenu.Item className={menuItemClass} onSelect={() => void navigate('/organizations/new')}>
            <Plus className="size-4" aria-hidden />
            {t('organizationSwitcher.create')}
          </DropdownMenu.Item>
        </DropdownMenu.Content>
      </DropdownMenu.Portal>
    </DropdownMenu.Root>
  )
}

function UserMenu({ user }: { user: User }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const signOut = useMutation({
    mutationFn: () => api<void>('/auth/logout', { method: 'POST' }),
    onSettled: () => {
      queryClient.clear()
      void navigate('/login', { replace: true })
    },
  })

  return (
    <DropdownMenu.Root>
      <DropdownMenu.Trigger asChild>
        <button
          type="button"
          aria-label={t('userMenu.label')}
          className="flex w-full items-center gap-2.5 rounded-md px-2 py-2 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-accent-600"
        >
          <CircleUser className="size-5 shrink-0 text-neutral-500" aria-hidden />
          <span className="min-w-0">
            <span className="block truncate font-medium text-neutral-900">{user.displayName}</span>
            <span className="block truncate text-xs text-neutral-500">{user.email}</span>
          </span>
        </button>
      </DropdownMenu.Trigger>
      <DropdownMenu.Portal>
        <DropdownMenu.Content side="top" align="start" sideOffset={6} className={menuContentClass}>
          <DropdownMenu.Label className={menuLabelClass}>{t('userMenu.signedInAs', { email: user.email })}</DropdownMenu.Label>
          <DropdownMenu.Separator className={menuSeparatorClass} />
          <DropdownMenu.Item className={menuItemClass} disabled={signOut.isPending} onSelect={() => signOut.mutate()}>
            <LogOut className="size-4" aria-hidden />
            {t('userMenu.signOut')}
          </DropdownMenu.Item>
        </DropdownMenu.Content>
      </DropdownMenu.Portal>
    </DropdownMenu.Root>
  )
}
