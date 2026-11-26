import { useTranslation } from 'react-i18next'
import { Navigate, useLocation } from 'react-router'
import { ApiError } from '@/lib/api'
import { problemMessage } from '@/lib/problems'
import { useMe } from '@/lib/queries'
import { ActiveOrganizationProvider } from './active-organization'
import { AppShell } from './app-shell'

/** Everything inside the panel needs a session; without one the visitor is sent to sign in. */
export function RequireAuth() {
  const { t } = useTranslation()
  const location = useLocation()
  const me = useMe()

  if (me.isPending) {
    return <p className="p-10 text-sm text-neutral-500">{t('app.loading')}</p>
  }
  if (me.isError) {
    if (me.error instanceof ApiError && me.error.status === 401) {
      return <Navigate to="/login" replace state={{ from: location.pathname }} />
    }
    return (
      <p role="alert" className="p-10 text-sm text-red-700">
        {problemMessage(t, me.error)}
      </p>
    )
  }
  return (
    <ActiveOrganizationProvider organizations={me.data.organizations}>
      <AppShell me={me.data} />
    </ActiveOrganizationProvider>
  )
}
