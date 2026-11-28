/**
 * The only way the panel talks to the API: same origin, the session cookie sent by the browser,
 * the CSRF token echoed on every write, and the active organization in its own header.
 */
export interface FieldProblem {
  pointer: string
  code: string
  detail: string
}

export interface Problem {
  type?: string
  title?: string
  status?: number
  detail?: string
  errors?: FieldProblem[]
  /** Extension members, such as the identifier of the wallet a conflict is about. */
  [member: string]: unknown
}

export class ApiError extends Error {
  readonly status: number
  readonly problem: Problem

  /** The API path the request went to, such as /entries: a signed-out session is told apart from a failed sign-in. */
  readonly path: string

  constructor(status: number, problem: Problem, path = '') {
    super(problem.title ?? `HTTP ${status}`)
    this.name = 'ApiError'
    this.status = status
    this.problem = problem
    this.path = path
  }

  /** The problem type's slug (the fragment of its URI), or http-<status> for untyped problems. */
  get code(): string {
    const type = this.problem.type
    if (type && type.includes('#')) {
      return type.slice(type.indexOf('#') + 1)
    }
    return `http-${this.status}`
  }
}

const CSRF_COOKIE = 'XSRF-TOKEN'
const CSRF_HEADER = 'X-XSRF-TOKEN'
const ORGANIZATION_HEADER = 'Organization-Id'
const IDEMPOTENCY_HEADER = 'Idempotency-Key'

function readCookie(name: string): string | undefined {
  const prefix = `${name}=`
  const cookie = document.cookie.split('; ').find((entry) => entry.startsWith(prefix))
  return cookie === undefined ? undefined : decodeURIComponent(cookie.slice(prefix.length))
}

async function csrfToken(refresh: boolean): Promise<string> {
  if (refresh || readCookie(CSRF_COOKIE) === undefined) {
    await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' })
  }
  return readCookie(CSRF_COOKIE) ?? ''
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  /** Sent as the Organization-Id header: the organization the request acts on. */
  organizationId?: string
  /** Sent as the Idempotency-Key header, a Structured Field string: the same key for every retry of one write. */
  idempotencyKey?: string
}

async function send(path: string, options: RequestOptions, refreshCsrf: boolean): Promise<Response> {
  const method = options.method ?? 'GET'
  const headers: Record<string, string> = { Accept: 'application/json, application/problem+json' }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (method !== 'GET') {
    headers[CSRF_HEADER] = await csrfToken(refreshCsrf)
  }
  if (options.organizationId !== undefined) {
    headers[ORGANIZATION_HEADER] = options.organizationId
  }
  if (options.idempotencyKey !== undefined) {
    headers[IDEMPOTENCY_HEADER] = `"${options.idempotencyKey}"`
  }
  return fetch(`/api/v1${path}`, {
    method,
    headers,
    credentials: 'same-origin',
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })
}

async function parse(response: Response): Promise<unknown> {
  const text = await response.text()
  if (text === '') {
    return undefined
  }
  try {
    return JSON.parse(text) as unknown
  } catch {
    return undefined
  }
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  let response = await send(path, options, false)
  if (response.status === 403 && (options.method ?? 'GET') !== 'GET') {
    const problem = (await parse(response.clone())) as Problem | undefined
    if (problem?.type?.endsWith('#csrf-token-invalid')) {
      response = await send(path, options, true)
    }
  }
  const data = await parse(response)
  if (!response.ok) {
    throw new ApiError(response.status, (data ?? {}) as Problem, path)
  }
  return data as T
}

/**
 * Downloads a file the API serves (a batch's file, for instance) with the session and the organization's header, and
 * hands it to the browser as a file to save, under the name the API gives it.
 */
export async function downloadFile(path: string, options: { organizationId?: string; fallbackName: string }): Promise<void> {
  const headers: Record<string, string> = { Accept: '*/*' }
  if (options.organizationId !== undefined) {
    headers[ORGANIZATION_HEADER] = options.organizationId
  }
  const response = await fetch(`/api/v1${path}`, { headers, credentials: 'same-origin' })
  if (!response.ok) {
    const data = await parse(response)
    throw new ApiError(response.status, (data ?? {}) as Problem, path)
  }
  const disposition = response.headers.get('Content-Disposition') ?? ''
  const name = /filename="?([^";]+)"?/.exec(disposition)?.[1] ?? options.fallbackName
  saveBlob(await response.blob(), name)
}

/** Hands a blob to the browser as a file to save. */
export function saveBlob(blob: Blob, name: string): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = name
  document.body.append(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}
