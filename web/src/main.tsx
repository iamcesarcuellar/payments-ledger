import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider } from 'react-router/dom'
import { router } from './app/router'
import { ConfirmProvider } from './components/ui/confirm-dialog'
import { startPanelLanguage } from './i18n'
import { ApiError } from './lib/api'
import './index.css'

/**
 * A session that ended (expired, or signed out elsewhere) sends the reader to sign in, and back to where they were once
 * they have. Only a 401 of the API does: a 403 is a permission the role lacks, shown on its screen, and a failed sign-in
 * is answered on the sign-in page itself.
 */
function sessionEnded(error: unknown): void {
  if (!(error instanceof ApiError) || error.status !== 401 || error.path.startsWith('/auth/')) {
    return
  }
  const here = window.location.pathname
  if (here === '/login' || here === '/register') {
    return
  }
  queryClient.clear()
  void router.navigate('/login', { replace: true, state: { from: here + window.location.search, expired: true } })
}

const queryClient = new QueryClient({
  queryCache: new QueryCache({ onError: sessionEnded }),
  mutationCache: new MutationCache({ onError: sessionEnded }),
  defaultOptions: {
    queries: {
      // A 4xx answer will not change on retry; only network failures and 5xx are retried, twice.
      retry: (failureCount, error) => !(error instanceof ApiError && error.status < 500) && failureCount < 2,
      // Back on a tab or a window, what the screen shows is read again: another tab, or another person, may have
      // changed it meanwhile (a hold released, a payout cancelled), and the screen shows the real state.
      refetchOnWindowFocus: true,
    },
  },
})

const container = document.getElementById('root')
if (container === null) {
  throw new Error('The #root element is missing from index.html')
}

// Nothing is shown before the reader's language is there: no text appears in one language and then in another.
void startPanelLanguage().then(() => {
  createRoot(container).render(
    <StrictMode>
      <QueryClientProvider client={queryClient}>
        <ConfirmProvider>
          <RouterProvider router={router} />
        </ConfirmProvider>
      </QueryClientProvider>
    </StrictMode>,
  )
})
