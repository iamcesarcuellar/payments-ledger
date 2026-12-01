import { createContext, use, useMemo, useState, type ReactNode } from 'react'
import type { Organization } from '@/lib/types'

/**
 * The organization the panel acts on. Its identifier goes in the Organization-Id header of every
 * organization request; the choice survives reloads in local storage.
 */
interface ActiveOrganizationValue {
  organizations: Organization[]
  active: Organization | undefined
  select: (organizationId: string) => void
}

const STORAGE_KEY = 'payments-ledger.active-organization'

const ActiveOrganizationContext = createContext<ActiveOrganizationValue | null>(null)

function readStoredId(): string | null {
  try {
    return window.localStorage.getItem(STORAGE_KEY)
  } catch {
    return null
  }
}

function storeId(organizationId: string): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, organizationId)
  } catch {
    // Storage may be unavailable (private mode); the choice then lasts until the page reloads.
  }
}

export function ActiveOrganizationProvider({
  organizations,
  children,
}: {
  organizations: Organization[]
  children: ReactNode
}) {
  const [selectedId, setSelectedId] = useState<string | null>(readStoredId)
  const active = organizations.find((organization) => organization.id === selectedId) ?? organizations[0]
  const value = useMemo<ActiveOrganizationValue>(
    () => ({
      organizations,
      active,
      select: (organizationId: string) => {
        storeId(organizationId)
        setSelectedId(organizationId)
      },
    }),
    [organizations, active],
  )
  return <ActiveOrganizationContext value={value}>{children}</ActiveOrganizationContext>
}

export function useActiveOrganization(): ActiveOrganizationValue {
  const value = use(ActiveOrganizationContext)
  if (value === null) {
    throw new Error('useActiveOrganization must be used inside ActiveOrganizationProvider')
  }
  return value
}
