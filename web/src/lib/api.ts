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

/** The CSRF cookie: with the __Host- prefix where cookies are Secure, over HTTPS; plain on the local HTTP stack. */
const CSRF_COOKIES = ['__Host-XSRF-TOKEN', 'XSRF-TOKEN']
const CSRF_HEADER = 'X-XSRF-TOKEN'
const ORGANIZATION_HEADER = 'Organization-Id'
const IDEMPOTENCY_HEADER = 'Idempotency-Key'

function readCookie(name: string): string | undefined {
  const prefix = `${name}=`
  const cookie = document.cookie.split('; ').find((entry) => entry.startsWith(prefix))
  return cookie === undefined ? undefined : decodeURIComponent(cookie.slice(prefix.length))
}

function readCsrfCookie(): string | undefined {
  for (const name of CSRF_COOKIES) {
    const value = readCookie(name)
    if (value !== undefined) {
      return value
    }
  }
  return undefined
}

async function csrfToken(refresh: boolean): Promise<string> {
  if (refresh || readCsrfCookie() === undefined) {
    await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' })
  }
  return readCsrfCookie() ?? ''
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

const writesOnTheirWay = new Map<string, Promise<unknown>>()

/**
 * A write asked for again while the same one is still on its way (a double click, a form submitted twice, a dialog
 * confirmed twice) shares the answer of the first and sends nothing more: the same method, path, organization,
 * idempotency key and body are the same write. Every write of the panel passes here, so each has one effect and the
 * screen shows one outcome. Once the answer has come, the next ask is a new request.
 */
export function once<T>(identity: unknown[], write: () => Promise<T>): Promise<T> {
  const key = JSON.stringify(identity)
  const onItsWay = writesOnTheirWay.get(key)
  if (onItsWay !== undefined) {
    return onItsWay as Promise<T>
  }
  const sent = write().finally(() => writesOnTheirWay.delete(key))
  writesOnTheirWay.set(key, sent)
  return sent
}

export function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET'
  if (method === 'GET') {
    return request<T>(path, options)
  }
  return once(
    [method, path, options.organizationId ?? null, options.idempotencyKey ?? null, options.body ?? null],
    () => request<T>(path, options),
  )
}

async function request<T>(path: string, options: RequestOptions): Promise<T> {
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
export async function downloadFile(
  path: string,
  options: { organizationId?: string; fallbackName: string },
): Promise<void> {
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
  saveBlob(await response.blob(), fileName(/filename="?([^";]+)"?/.exec(disposition)?.[1], options.fallbackName))
}

/**
 * The name a download is saved under (ADR 167): the API's, kept to letters, digits, dots, hyphens and underscores, so
 * that it names no folder and no other kind of file; the fallback when nothing of it is left.
 */
export function fileName(given: string | undefined, fallback: string): string {
  const kept = (given ?? '')
    .replace(/[^A-Za-z0-9._-]+/g, '-')
    .replace(/^[.-]+/, '')
    .slice(0, 120)
  return kept === '' ? fallback : kept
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
