import { ApiError, type Problem } from './api'

/**
 * The simulated rail's own API, reached through the panel's origin (/simulator/api). It is a tool of the local
 * stack: no session, no CSRF token, no organization. Its errors are RFC 9457 problems, like the ledger's.
 */
export async function simulator<T>(path: string, options: { method?: 'GET' | 'POST' | 'PUT'; body?: unknown } = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json, application/problem+json' }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  const response = await fetch(`/simulator/api/v1${path}`, {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })
  const text = await response.text()
  let data: unknown
  try {
    data = text === '' ? undefined : (JSON.parse(text) as unknown)
  } catch {
    data = undefined
  }
  if (!response.ok) {
    throw new ApiError(response.status, (data ?? {}) as Problem)
  }
  return data as T
}
