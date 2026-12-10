import * as DropdownMenu from '@radix-ui/react-dropdown-menu'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import {
  Activity,
  ArrowDownToLine,
  ArrowUpFromLine,
  Check,
  ChevronsUpDown,
  CircleUser,
  FileSpreadsheet,
  Fingerprint,
  FlaskConical,
  KeyRound,
  LayoutDashboard,
  ListTree,
  Lock,
  LogOut,
  Menu,
  Percent,
  Plus,
  Scale,
  ScrollText,
  ShieldCheck,
  Users,
  Wallet,
  Webhook,
  X,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useId, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { NavLink, Outlet, ScrollRestoration, useLocation, useNavigate, useNavigation } from 'react-router'
import { LanguageSwitcher } from '@/components/language-switcher'
import { menuContentClass, menuItemClass, menuLabelClass, menuSeparatorClass } from '@/components/ui/menu'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { visibleGroups } from '@/lib/permissions'
import type { Me, Permission, User } from '@/lib/types'
import { useActiveOrganization } from './active-organization'

/** One entry of the menu, shown only to whoever holds its permission. */
interface NavItem {
  to: string
  label: string
  icon: LucideIcon
  permission?: Permission
  end?: boolean
}

/**
 * The menu by groups (ADR 119), the dashboard first. The simulator is not part of the product: it is the simulated rail
 * and bank, so it sits apart, below everything else, framed and labelled as such.
 */
const GROUPS: { id: string; items: NavItem[] }[] = [
  {
    id: 'overview',
    items: [{ to: '/', end: true, label: 'nav.dashboard', icon: LayoutDashboard, permission: 'dashboard.view' }],
  },
  {
    id: 'ledger',
    items: [
      { to: '/accounts', label: 'nav.accounts', icon: ListTree, permission: 'accounts.view' },
      { to: '/wallets', label: 'nav.wallets', icon: Wallet, permission: 'wallets.view' },
      { to: '/entries', label: 'nav.entries', icon: ScrollText, permission: 'entries.view' },
      { to: '/holds', label: 'nav.holds', icon: Lock, permission: 'holds.view' },
      { to: '/seals', label: 'nav.seals', icon: ShieldCheck, permission: 'seals.view' },
    ],
  },
  {
    id: 'money',
    items: [
      { to: '/payments', label: 'nav.payments', icon: ArrowDownToLine, permission: 'payments.view' },
      { to: '/payouts', label: 'nav.payouts', icon: ArrowUpFromLine, permission: 'payouts.view' },
      { to: '/pricing', label: 'nav.pricing', icon: Percent, permission: 'pricing.view' },
    ],
  },
  {
    id: 'control',
    items: [
      { to: '/reconciliation', label: 'nav.reconciliation', icon: Scale, permission: 'reconciliation.view' },
      { to: '/reports', label: 'nav.reports', icon: FileSpreadsheet, permission: 'reports.view' },
      { to: '/health', label: 'nav.health', icon: Activity, permission: 'events.view' },
    ],
  },
  {
    id: 'integrations',
    items: [
      { to: '/webhooks', label: 'nav.webhooks', icon: Webhook, permission: 'webhooks.view' },
      { to: '/tokens', label: 'nav.tokens', icon: KeyRound, permission: 'tokens.view' },
    ],
  },
  {
    id: 'organization',
    items: [
      { to: '/organization', label: 'nav.organization', icon: Users },
      { to: '/security', label: 'nav.security', icon: Fingerprint, permission: 'security.view' },
    ],
  },
]

export function AppShell({ me }: { me: Me }) {
  const { t } = useTranslation()
  const { active } = useActiveOrganization()
  const location = useLocation()
  const navigation = useNavigation()
  // On a narrow screen the menu is open on the page where it was opened only: a page chosen in it closes it.
  const [openOn, setOpenOn] = useState<string | null>(null)
  const open = openOn === location.pathname
  const navId = useId()

  useEffect(() => {
    document.title = t('app.name')
  }, [t])

  return (
    <div className="flex min-h-screen flex-col lg:flex-row">
      <a
        href="#main"
        className="sr-only z-50 rounded-md bg-white px-3 py-2 text-sm font-medium text-accent-700 focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:outline-2 focus:outline-accent-600"
      >
        {t('nav.skip')}
      </a>
      <aside className="flex shrink-0 flex-col border-b border-neutral-200 bg-white lg:sticky lg:top-0 lg:h-screen lg:w-64 lg:overflow-y-auto lg:border-r lg:border-b-0 print:hidden">
        <div className="flex items-center gap-3 px-5 pt-5 pb-4">
          <span className="mr-auto text-sm font-semibold tracking-tight text-neutral-900">{t('app.name')}</span>
          {/* On a narrow screen the language is chosen up here, in sight with the menu closed; on a wide one, below. */}
          <LanguageSwitcher className="lg:hidden" />
          <button
            type="button"
            className="inline-flex items-center gap-1.5 rounded-md border border-neutral-300 px-2.5 py-1.5 text-sm text-neutral-800 hover:bg-neutral-50 focus-visible:outline-2 focus-visible:outline-accent-600 lg:hidden"
            aria-expanded={open}
            aria-controls={navId}
            onClick={() => setOpenOn(open ? null : location.pathname)}
          >
            {open ? <X className="size-4" aria-hidden /> : <Menu className="size-4" aria-hidden />}
            {open ? t('nav.close') : t('nav.open')}
          </button>
        </div>
        {/* Up here, in sight at any height of the window and with the menu closed on a narrow screen. */}
        <p className="mx-5 mb-4 rounded-md bg-neutral-50 px-3 py-2 text-xs text-neutral-600">{t('demo.badge')}</p>
        <div id={navId} className={cn('flex-col lg:flex lg:flex-1', open ? 'flex' : 'hidden')}>
          <div className="px-3">
            <OrganizationSwitcher />
          </div>
          <nav aria-label={t('nav.main')} className="mt-4 flex flex-col gap-4 px-3">
            {visibleGroups(GROUPS, active?.permissions).map((group) => {
              const headingId = `${navId}-${group.id}`
              return (
                <div key={group.id} role="group" aria-labelledby={headingId}>
                  <p
                    id={headingId}
                    className="px-3 pb-1 text-xs font-semibold tracking-wide text-neutral-600 uppercase"
                  >
                    {t(`nav.groups.${group.id}`)}
                  </p>
                  <div className="flex flex-col gap-0.5">
                    {group.items.map((item) => (
                      <SidebarLink
                        key={item.to}
                        to={item.to}
                        end={item.end}
                        icon={<item.icon className="size-4" aria-hidden />}
                      >
                        {t(item.label)}
                      </SidebarLink>
                    ))}
                  </div>
                </div>
              )
            })}
          </nav>
          <div className="mt-6 flex flex-col gap-3 p-3 lg:mt-auto">
            <section
              aria-labelledby={`${navId}-simulated`}
              className="rounded-md border border-dashed border-amber-300 bg-amber-50/60 p-2"
            >
              <p
                id={`${navId}-simulated`}
                className="flex items-center gap-1.5 px-1 pb-1 text-xs font-semibold text-amber-900"
              >
                <FlaskConical className="size-3.5" aria-hidden />
                {t('nav.simulatedTitle')}
              </p>
              <p className="px-1 pb-2 text-xs text-amber-900">{t('nav.simulatedBody')}</p>
              <SidebarLink to="/simulator" icon={<FlaskConical className="size-4" aria-hidden />}>
                {t('nav.simulator')}
              </SidebarLink>
            </section>
            <LanguageSwitcher className="hidden lg:flex" />
            <UserMenu user={me.user} />
          </div>
        </div>
      </aside>
      <main id="main" tabIndex={-1} className="min-w-0 flex-1 focus:outline-none">
        {navigation.state === 'loading' && (
          <div role="status" className="h-0.5 w-full animate-pulse bg-accent-600 motion-reduce:animate-none">
            <span className="sr-only">{t('states.loadingPage')}</span>
          </div>
        )}
        <div className="mx-auto max-w-6xl px-4 py-8 sm:px-8 sm:py-10 print:max-w-none print:px-0 print:py-0">
          <Outlet />
        </div>
      </main>
      {/* A screen opened from the menu or a link starts at its top; going back returns where the person was. Outside the
          router's server rendering it writes no script into the page, which the content security policy would refuse. */}
      <ScrollRestoration />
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
          'flex items-center gap-2.5 rounded-md px-3 py-2 text-sm transition-colors focus-visible:outline-2 focus-visible:outline-accent-600',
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

  // Not modal: a modal menu locks the page's scroll with a style element it writes into the page, which the content
  // security policy refuses, as it refuses every style that does not come from the panel's own files.
  return (
    <DropdownMenu.Root modal={false}>
      <DropdownMenu.Trigger asChild>
        {/* Its name is what it shows, and then what it does: the visible text is part of the accessible name. */}
        <button
          type="button"
          className="flex w-full items-center justify-between gap-2 rounded-md border border-neutral-200 bg-white px-3 py-2 text-left text-sm hover:bg-neutral-50 focus-visible:outline-2 focus-visible:outline-accent-600"
        >
          <span className="min-w-0">
            <span className="block truncate font-medium text-neutral-900">
              {active?.name ?? t('organizationSwitcher.none')}
            </span>
            {active !== undefined && (
              <span className="block text-xs text-neutral-600">{t(`roles.${active.role}`)}</span>
            )}
            <span className="sr-only">{t('organizationSwitcher.label')}</span>
          </span>
          <ChevronsUpDown className="size-4 shrink-0 text-neutral-500" aria-hidden />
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
    <DropdownMenu.Root modal={false}>
      <DropdownMenu.Trigger asChild>
        <button
          type="button"
          className="flex w-full items-center gap-2.5 rounded-md px-2 py-2 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-accent-600"
        >
          <CircleUser className="size-5 shrink-0 text-neutral-500" aria-hidden />
          <span className="min-w-0">
            <span className="block truncate font-medium text-neutral-900">{user.displayName}</span>
            <span className="block truncate text-xs text-neutral-600">{user.email}</span>
            <span className="sr-only">{t('userMenu.label')}</span>
          </span>
        </button>
      </DropdownMenu.Trigger>
      <DropdownMenu.Portal>
        <DropdownMenu.Content side="top" align="start" sideOffset={6} className={menuContentClass}>
          <DropdownMenu.Label className={menuLabelClass}>
            {t('userMenu.signedInAs', { email: user.email })}
          </DropdownMenu.Label>
          <DropdownMenu.Separator className={menuSeparatorClass} />
          <DropdownMenu.Item className={menuItemClass} onSelect={() => void navigate('/password')}>
            <KeyRound className="size-4" aria-hidden />
            {t('userMenu.changePassword')}
          </DropdownMenu.Item>
          <DropdownMenu.Item className={menuItemClass} disabled={signOut.isPending} onSelect={() => signOut.mutate()}>
            <LogOut className="size-4" aria-hidden />
            {t('userMenu.signOut')}
          </DropdownMenu.Item>
        </DropdownMenu.Content>
      </DropdownMenu.Portal>
    </DropdownMenu.Root>
  )
}
