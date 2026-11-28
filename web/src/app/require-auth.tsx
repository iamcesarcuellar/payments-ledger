import { Navigate, useLocation } from 'react-router'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ApiError } from '@/lib/api'
import { useMe } from '@/lib/queries'
import { ActiveOrganizationProvider } from './active-organization'
import { AppShell } from './app-shell'

/** Everything inside the panel needs a session; without one the visitor is sent to sign in, and back here afterwards. */
export function RequireAuth() {
  const location = useLocation()
  const me = useMe()

  if (me.isPending) {
    return <LoadingState className="p-10" />
  }
  if (me.isError) {
    if (me.error instanceof ApiError && me.error.status === 401) {
      return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
    }
    return (
      <div className="p-10">
        <ErrorState of={me} />
      </div>
    )
  }
  return (
    <ActiveOrganizationProvider organizations={me.data.organizations}>
      <AppShell me={me.data} />
    </ActiveOrganizationProvider>
  )
}
