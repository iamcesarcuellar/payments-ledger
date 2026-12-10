// The examples of the API reference (ADR 288): at least one call of each operation of the API, recorded against the stack
// under test with the demo data in English, and kept in docs/api/examples, one file for each resource of the reference.
// Plain Node, no package: make examples runs it in a one-off container of the pinned Node image, on the stack's network,
// once the demo data is loaded (deploy/docs/examples.sh). It talks to the API as the panel does, through the panel's
// address, and to the rail's own operations at the API itself. What it writes is synthetic and set in Medellín, as the
// demo data is.
//
// Each operation is called with the credential it takes: the API token this recording makes for Demo Marketplace SAS,
// which holds every scope a token may hold, or, for what only a person may do, the session of the demo's owner, who
// names the organization. An example is the request and its answer; the reference writes the command that sends it.
// Calls that change the demo's story act on records the recording makes for itself, or on what the demo left for them
// (an open difference, a proposal waiting for its approval). An operation that is not worth calling has its reason, and
// the example of its commonest error. The system's health is a picture of a live system, whose events spread over the
// partitions of each topic by the identifiers of their accounts, which the API draws at random: its example is recorded
// first, on the quiet stack, before the demo data, by the owner of an organization registered for it (the phase quiet).
// Then every identifier, instant, date and secret is replaced by a fixed one, so that two recordings write the same files:
//   - an identifier by 019ae000-0000-7000-8000-<its number>, numbered in the order the files show them, but those the
//     demo data fixes already (019ac7a0-0000-7000-8000-…), which stay; a hexadecimal identifier of 32 digits (a message's,
//     a trace's) and a span's in a traceparent, and a page's cursor, by a numbered fake;
//   - the recording's hour (the one the demo data began in) becomes 2 December 2026, 10:00 in Medellín (15:00 UTC). An
//     instant of the demo data's loading becomes 10:05; an instant of the recording becomes the instant of the call it
//     falls in, 10:10 plus five seconds for each call before it, so that what happens in the background while the
//     recording waits for it lands in the same call every time; an instant before the demo data, within six hours,
//     becomes the hour plus its rank among those, in seconds. A midnight in Medellín becomes the same midnight's distance
//     in days; a whole hour from the recording's, its distance in hours; any other instant, the one it is a whole number
//     of minutes from (an expiry, a period), and otherwise its distance in whole hours plus its rank among those of that
//     hour; and a date, its distance in days;
//   - a webhook delivery's own instants become its event's, since a delivery is made in the background as soon as its
//     event is published; an instant that says when a job or a consumer was last measured (measuredAt, lastSucceededAt...)
//     becomes the hour's last second; and an age (oldestWaitingSeconds...) is counted again from the instants it joins;
//   - a duration measured in the background (lateByMs, an attempt's durationMs) by a fixed one, and a merchant code,
//     which the ledger draws at random, by 90000000 and its number;
//   - an API token, a webhook's secret and a hash by a fake that says it is one.
// A recording that crosses a whole hour would split its hourly figures: it stops, and asks to be run again.
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'

const PANEL = process.env.LEDGER_PANEL_URL ?? 'http://web:8080'
const API = process.env.LEDGER_API_URL ?? 'http://api:8080'
const SIMULATOR = `${PANEL}/simulator/api/v1`
const RECEIVERS = `${process.env.LEDGER_SIMULATOR_URL ?? 'http://simulator:8080'}/webhooks`
const DOCUMENT = JSON.parse(readFileSync(process.env.LEDGER_OPENAPI ?? '/demo/openapi.json', 'utf8'))
const OUT = process.env.LEDGER_EXAMPLES ?? '/examples'
const RAW = process.env.LEDGER_EXAMPLES_RAW
// quiet: the system's health on the quiet stack, kept unchanged in RAW/quiet.json; examples: the rest, once the demo data is
// loaded, and every file.
const PHASE = process.env.LEDGER_EXAMPLES_PHASE ?? 'examples'
const QUIET = `${RAW ?? '/raw'}/quiet.json`
const MARKETPLACE = 'Demo Marketplace SAS'
const HOUR = 3_600_000
const DAY = 86_400_000
const MEDELLIN = 5 * HOUR
const BEGAN = Number(process.env.LEDGER_EXAMPLES_BEGAN || Date.now())
const SLOT = Math.floor(BEGAN / HOUR) * HOUR
const pause = (millis) => new Promise((resolve) => setTimeout(resolve, millis))
const api = (path) => `/api/v1${path}`

// --- calls ---------------------------------------------------------------------------------------------------------------

/** A person's session: its cookies. */
const session = () => ({ cookies: new Map() })
const state = { token: undefined, owner: session(), marketplace: undefined }

/** One request: a 429 (over the API's limit) is sent again once the wait its Retry-After names has passed. */
async function send(method, path, { as = 'token', organization, key, body, headers = {} } = {}) {
  for (let attempt = 1; ; attempt += 1) {
    const answer = await sendOnce(method, path, { as, organization, key, body, headers })
    if (answer.status !== 429 || attempt === 10) return answer
    await pause(Math.max(1, Number(answer.retryAfter ?? '1')) * 1000)
  }
}

async function sendOnce(method, path, { as, organization, key, body, headers: extra }) {
  const headers = { Accept: 'application/json, application/problem+json, text/csv, application/xml, */*' }
  if (as === 'token') headers.Authorization = `Bearer ${state.token}`
  else if (as.token !== undefined) headers.Authorization = `Bearer ${as.token}`
  else if (as.cookies !== undefined) {
    const csrf = as.cookies.get('__Host-XSRF-TOKEN') ?? as.cookies.get('XSRF-TOKEN')
    if (csrf !== undefined && method !== 'GET') headers['X-XSRF-TOKEN'] = csrf
    if (as.cookies.size > 0) headers.Cookie = [...as.cookies].map(([name, value]) => `${name}=${value}`).join('; ')
  }
  if (organization !== undefined) headers['Organization-Id'] = organization
  if (key !== undefined) headers['Idempotency-Key'] = key
  if (body !== undefined) headers['Content-Type'] = typeof body === 'string' ? 'application/xml' : 'application/json'
  Object.assign(headers, extra)
  const response = await fetch((path.startsWith('/rail/') ? API : PANEL) + path, {
    method,
    headers,
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body),
  })
  if (as.cookies !== undefined) {
    for (const cookie of response.headers.getSetCookie()) {
      const [pair, ...attributes] = cookie.split(';')
      const separator = pair.indexOf('=')
      const name = pair.slice(0, separator).trim()
      const value = pair.slice(separator + 1).trim()
      if (value === '' || attributes.some((attribute) => /^\s*max-age=0\s*$/i.test(attribute))) as.cookies.delete(name)
      else as.cookies.set(name, value)
    }
  }
  const type = (response.headers.get('content-type') ?? '').split(';')[0].trim() || undefined
  const bytes = Buffer.from(await response.arrayBuffer())
  let read
  if (bytes.length === 0) read = undefined
  else if (type === 'application/json' || type === 'application/problem+json') read = JSON.parse(bytes.toString('utf8'))
  else if (type !== undefined && (type.startsWith('text/') || type.endsWith('xml'))) read = bytes.toString('utf8')
  else read = { size: bytes.length }
  return { status: response.status, type, body: read, retryAfter: response.headers.get('retry-after') ?? undefined }
}

/** A request to the simulated rail's and bank's own API, through the panel's address; it takes no credential. */
async function simulator(method, path, body) {
  const response = await fetch(SIMULATOR + path, {
    method,
    headers: body === undefined ? { Accept: 'application/json' } : { Accept: 'application/json', 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await response.text()
  if (!response.ok) throw new Error(`the simulator answered ${response.status}: ${text}`)
  return text === '' ? undefined : JSON.parse(text)
}

// --- what is recorded --------------------------------------------------------------------------------------------------------

const examples = new Map()
const reasons = new Map()
const operations = new Map()
for (const [path, item] of Object.entries(DOCUMENT.paths)) {
  for (const method of ['get', 'post', 'put', 'patch', 'delete']) {
    if (item[method] !== undefined) operations.set(`${method.toUpperCase()} ${path}`, item[method])
  }
}

/**
 * Calls an operation and records the call: `operation` is the document's ("POST /api/v1/entries"), `path` the request's.
 * Unless `as` names one, the credential is the one the operation takes: none, a person's session (the demo's owner, in
 * Demo Marketplace SAS) or the recording's API token. An idempotency key goes only where the operation reads one. The
 * answer must have one of the statuses wanted (any success, when none is named), or the recording stops.
 */
async function call(operation, path, { as, organization, key, body, headers, wanted, record = true } = {}) {
  const described = operations.get(operation)
  if (described === undefined) throw new Error(`${operation} is no operation of the document`)
  const [method] = operation.split(' ')
  const declares = (name) => (described.parameters ?? []).some((parameter) => parameter.in === 'header' && parameter.name === name)
  const open = Array.isArray(described.security) && described.security.length === 0
  const railOnly = (described.security ?? []).some((requirement) => 'railSignature' in requirement)
  const who = as ?? (open || railOnly ? {} : described['x-person-only'] === true ? state.owner : 'token')
  const chosen = organization ?? (who.cookies !== undefined && declares('Organization-Id') ? state.marketplace : undefined)
  const sentKey = key !== undefined && declares('Idempotency-Key') ? key : undefined
  const at = Date.now()
  const answer = await send(method, path, { as: who, organization: chosen, key: sentKey, body, headers })
  if (wanted === undefined ? answer.status < 200 || answer.status > 299 : !wanted.includes(answer.status)) {
    const fields = Array.isArray(answer.body?.errors) ? ` ${JSON.stringify(answer.body.errors)}` : ''
    const problem = typeof answer.body?.type === 'string' ? `: ${answer.body.type} ${answer.body.detail ?? ''}${fields}` : ''
    throw new Error(`${operation} answered ${answer.status} where ${wanted?.join(' or ') ?? 'a success'} was wanted${problem}`)
  }
  if (record) {
    const request = { method, path, credential: who === 'token' || who.token !== undefined ? 'token' : who.cookies !== undefined ? 'session' : 'none' }
    if (chosen !== undefined) request.organization = true
    const shown = { ...(sentKey === undefined ? {} : { 'Idempotency-Key': sentKey }), ...(headers ?? {}) }
    if (Object.keys(shown).length > 0) request.headers = shown
    if (body !== undefined) request.body = body
    const response = { status: answer.status }
    if (answer.type !== undefined && answer.body !== undefined) response.type = answer.type
    if (answer.body?.size !== undefined && Object.keys(answer.body).length === 1) response.size = answer.body.size
    else if (answer.body !== undefined) response.body = answer.body
    // `at`, when the call was sent, places its instants (normalized), and is not written.
    examples.set(operation, [...(examples.get(operation) ?? []), { request, response, at }])
  }
  return answer.body
}

/** Reads without recording, with the recording's token unless a credential is named. */
async function read(path, as = 'token') {
  const answer = await send('GET', path, { as, organization: as === 'token' ? undefined : state.marketplace })
  if (answer.status !== 200) throw new Error(`GET ${path} answered ${answer.status}`)
  return answer.body
}

/** Asks until the check answers something, every quarter of a second and then less often, for up to two minutes. */
async function until(description, check) {
  for (let waited = 0, step = 250; waited < 120_000; waited += step, step = Math.min(step * 2, 4000)) {
    const found = await check()
    if (found !== undefined && found !== false) return found
    await pause(step)
  }
  throw new Error(`${description} did not happen in time`)
}

/**
 * Waits until the outbox has published every event and every consumer has read every one, as measured after the wait
 * began: the worker measures in the background, and a measure from before the last call would not count its events.
 */
async function caughtUp() {
  const since = Date.now()
  const fresh = (at) => at != null && Date.parse(at) >= since
  await until('every consumer caught up', async () => {
    const health = await read(api('/health'))
    return health.outbox.pending === 0 && fresh(health.outbox.measuredAt)
      && health.consumers.every((consumer) => consumer.lag === 0 && fresh(consumer.measuredAt))
  })
}

// --- the recording -----------------------------------------------------------------------------------------------------------

async function record() {
  const owner = state.owner
  const newcomer = session()

  // The panel's own calls, with no credential, and a person's own account.
  await call('GET /api/v1/auth/csrf', api('/auth/csrf'), { as: owner })
  await call('GET /api/v1/auth/settings', api('/auth/settings'), { as: owner })
  await call('POST /api/v1/auth/login', api('/auth/login'), { as: owner, body: { email: 'demo@example.com', password: 'password' } })
  await call('GET /api/v1/me', api('/me'))
  await send('GET', api('/auth/csrf'), { as: newcomer })
  await call('POST /api/v1/auth/register', api('/auth/register'), {
    as: newcomer,
    body: { displayName: 'Sebastián Arango', email: 'sebastian.arango@example.com', organizationName: 'Tienda Demo Robledo SAS', password: 'an example passphrase from Medellín' },
  })
  await call('PUT /api/v1/me/password', api('/me/password'), {
    as: newcomer,
    body: { currentPassword: 'an example passphrase from Medellín', newPassword: 'another example passphrase from Laureles' },
  })

  // The person's organizations, one more, and its name.
  const organizations = await call('GET /api/v1/organizations', api('/organizations'))
  state.marketplace = organizations.items.find((item) => item.name === MARKETPLACE)?.id
  if (state.marketplace === undefined) throw new Error(`${MARKETPLACE} is not among the demo owner's organizations`)
  const another = await call('POST /api/v1/organizations', api('/organizations'), { body: { name: 'Demo Logistics El Poblado SAS' } })
  await call('PATCH /api/v1/organization', api('/organization'), { as: owner, organization: another.id, body: { name: 'Demo Logistics Belén SAS' } })

  // API tokens: the one the other examples use, one that only reads payments, and one revoked.
  const scopes = await call('GET /api/v1/organization/tokens/scopes', api('/organization/tokens/scopes'))
  const created = await call('POST /api/v1/organization/tokens', api('/organization/tokens'), {
    body: { name: 'Back office of the reference examples', scopes: scopes.grantable },
  })
  state.token = created.secret
  const reader = await call('POST /api/v1/organization/tokens', api('/organization/tokens'), {
    record: false,
    body: { name: 'Payments reader of the reference examples', scopes: ['payments.view'] },
  })
  const doomed = await call('POST /api/v1/organization/tokens', api('/organization/tokens'), {
    record: false,
    body: { name: 'A token of the reference examples to revoke', scopes: ['payments.view'] },
  })
  await call('GET /api/v1/organization/tokens', api('/organization/tokens'))
  await call('GET /api/v1/organization/tokens/{tokenId}', api(`/organization/tokens/${created.id}`))
  await call('POST /api/v1/organization/tokens/{tokenId}/revoke', api(`/organization/tokens/${doomed.id}/revoke`))
  await call('GET /api/v1/organization', api('/organization'))

  // Members: an invitation made and cancelled, a role changed and a member removed. The demo invites its viewer, and an
  // invitation becomes a membership when its person signs in: the viewer signs in first.
  const viewerSession = session()
  await send('GET', api('/auth/csrf'), { as: viewerSession })
  await send('POST', api('/auth/login'), { as: viewerSession, body: { email: 'viewer@example.com', password: 'password' } })
  const members = await call('GET /api/v1/organization/members', api('/organization/members'))
  const viewer = members.items.find((item) => item.email === 'viewer@example.com')
  if (viewer === undefined) throw new Error('the demo viewer is not a member of the marketplace once signed in')
  const invitation = await call('POST /api/v1/organization/invitations', api('/organization/invitations'), { body: { email: 'santiago.uribe@example.com', role: 'viewer' } })
  await call('GET /api/v1/organization/invitations', api('/organization/invitations'))
  await call('DELETE /api/v1/organization/invitations/{invitationId}', api(`/organization/invitations/${invitation.id}`))
  await call('PATCH /api/v1/organization/members/{userId}', api(`/organization/members/${viewer.userId}`), { body: { role: 'operator' } })
  await call('DELETE /api/v1/organization/members/{userId}', api(`/organization/members/${viewer.userId}`))
  await call('GET /api/v1/organization/security-events', api('/organization/security-events?limit=2'))

  // Accounts: the chart, an account of the organization's own, renamed, closed and reopened, and the currencies.
  const chart = (await call('GET /api/v1/accounts', api('/accounts'))).items
  const system = (purpose) => chart.find((item) => item.purpose === purpose && item.currency === 'COP')
  const expenses = chart.find((item) => item.purpose === 'expenses')
  const supplies = await call('POST /api/v1/accounts', api('/accounts'), {
    body: { code: `${expenses.code}.10`, name: 'Cleaning supplies, Laureles branch', kind: 'posting', parentId: expenses.id, currency: 'COP', balanceConstraint: 'none' },
  })
  await call('GET /api/v1/accounts/{accountId}', api(`/accounts/${supplies.id}`))
  await call('PATCH /api/v1/accounts/{accountId}', api(`/accounts/${supplies.id}`), { body: { name: 'Cleaning and coffee supplies, Laureles branch' } })
  await call('POST /api/v1/accounts/{accountId}/close', api(`/accounts/${supplies.id}/close`))
  await call('POST /api/v1/accounts/{accountId}/reopen', api(`/accounts/${supplies.id}/reopen`))
  await call('GET /api/v1/currencies', api('/currencies'))

  // Wallets: the merchants of the demo, and a customer's wallet with its document, closed and reopened.
  await call('GET /api/v1/wallets', api('/wallets?limit=2'))
  const wallets = (await read(api('/wallets?limit=50'))).items
  const flowers = wallets.find((item) => item.holder.externalReference === 'MER-0001')
  const cafe = wallets.find((item) => item.holder.externalReference === 'MER-0002')
  const customer = await call('POST /api/v1/wallets', api('/wallets'), {
    body: { currency: 'COP', holder: { kind: 'customer', externalReference: 'CUS-0101', name: 'Mariana Zapata' } },
  })
  await call('GET /api/v1/wallets/{walletId}', api(`/wallets/${customer.id}`))
  await call('PUT /api/v1/wallets/{walletId}/holder/document', api(`/wallets/${customer.id}/holder/document`), { body: { type: 'cc', number: '9990000101' } })
  await call('POST /api/v1/wallets/{walletId}/close', api(`/wallets/${customer.id}/close`))
  await call('POST /api/v1/wallets/{walletId}/reopen', api(`/wallets/${customer.id}/reopen`))

  // Entries: one recorded and reversed, a page of them, the trail of a payment, and the organization's balance.
  const entry = await call('POST /api/v1/entries', api('/entries'), {
    key: 'example-entry-0001',
    body: {
      description: 'Cleaning supplies for the Laureles branch, paid from the bank',
      lines: [
        { accountId: supplies.id, side: 'debit', amount: 18_450_000, currency: 'COP' },
        { accountId: system('payout_bank').id, side: 'credit', amount: 18_450_000, currency: 'COP' },
      ],
    },
  })
  await call('GET /api/v1/entries', api('/entries?limit=2'))
  await call('GET /api/v1/entries/{entryId}', api(`/entries/${entry.id}`))
  await call('POST /api/v1/entries/{entryId}/reverse', api(`/entries/${entry.id}/reverse`), {
    key: 'example-reversal-0001',
    body: { description: 'The cleaning supplies were charged to the wrong branch' },
  })
  const completed = (await read(api(`/payments?walletId=${flowers.id}&status=completed&limit=50`))).items
  const untouched = completed.filter((item) => item.refundedAmount + item.refundPendingAmount === 0 && item.latestReturn === null)
  if (untouched.length < 2) throw new Error('the demo left fewer than two payments of Flores Demo Santa Elena to refund and to return')
  const [refunded, returned] = untouched
  const origin = (await read(api(`/entries/${refunded.entryId}`))).origin
  await call('GET /api/v1/entries/trail', api(`/entries/trail?origin=${origin.type}:${origin.id}`))
  await call('GET /api/v1/balance', api('/balance'))

  // Movements: the flower shop's account, once its projection has caught up with the ledger.
  await until('the movements projection catching up', async () => (await read(api(`/accounts/${flowers.account.id}/movements?limit=1`))).projection.complete === true)
  await call('GET /api/v1/accounts/{accountId}/movements', api(`/accounts/${flowers.account.id}/movements?limit=2`))
  await call('GET /api/v1/accounts/{accountId}/movements/summary', api(`/accounts/${flowers.account.id}/movements/summary`))

  // Holds: one captured into another wallet, one released.
  const hold = await call('POST /api/v1/holds', api('/holds'), {
    key: 'example-hold-0001',
    body: { accountId: cafe.account.id, amount: 6_500_000, currency: 'COP', description: 'Flowers for the café, ordered from Flores Demo Santa Elena', expiresIn: 172_800 },
  })
  await call('GET /api/v1/holds', api('/holds?limit=2'))
  await call('GET /api/v1/holds/{holdId}', api(`/holds/${hold.id}`))
  await call('POST /api/v1/holds/{holdId}/capture', api(`/holds/${hold.id}/capture`), {
    key: 'example-capture-0001',
    body: { amount: 5_800_000, description: 'Flowers delivered: the final price', destinations: [{ accountId: flowers.account.id, amount: 5_800_000 }] },
  })
  const table = await call('POST /api/v1/holds', api('/holds'), {
    key: 'example-hold-0002',
    record: false,
    body: { accountId: cafe.account.id, amount: 2_000_000, currency: 'COP', description: 'A table kept for a private event' },
  })
  await call('POST /api/v1/holds/{holdId}/release', api(`/holds/${table.id}/release`))

  // Payment keys: one registered with the rail, its QR code, and cancelled.
  await call('GET /api/v1/wallets/{walletId}/payment-keys', api(`/wallets/${flowers.id}/payment-keys`))
  const key = await call('POST /api/v1/wallets/{walletId}/payment-keys', api(`/wallets/${flowers.id}/payment-keys`), {
    key: 'example-key-0001',
    body: { type: 'mobile', value: '3995550299' },
  })
  await until('the key registered with the rail', async () => (await read(api(`/wallets/${flowers.id}/payment-keys`))).items.find((item) => item.id === key.id && item.status === 'active'))
  await call('GET /api/v1/wallets/{walletId}/payment-keys/{keyId}/qr-code', api(`/wallets/${flowers.id}/payment-keys/${key.id}/qr-code?amount=8500000&reference=PEDIDO-0042`))
  await call('POST /api/v1/wallets/{walletId}/payment-keys/{keyId}/cancel', api(`/wallets/${flowers.id}/payment-keys/${key.id}/cancel`))
  await until('the key cancelled at the rail', async () => (await read(api(`/wallets/${flowers.id}/payment-keys`))).items.find((item) => item.id === key.id && item.status === 'cancelled'))

  // Payments: a page of them, one payment, a refund of part of one and the return of another.
  await call('GET /api/v1/payments', api('/payments?limit=2'))
  await call('GET /api/v1/payments/{paymentId}', api(`/payments/${refunded.id}`))
  const refund = await call('POST /api/v1/payments/{paymentId}/refunds', api(`/payments/${refunded.id}/refunds`), {
    key: 'example-refund-0001',
    body: { amount: 1_500_000, reason: 'goods_returned' },
  })
  await until('the refund answered by the rail', async () => (await read(api(`/payments/${refunded.id}/refunds/${refund.id}`))).status !== 'pending')
  await call('GET /api/v1/payments/{paymentId}/refunds', api(`/payments/${refunded.id}/refunds`))
  await call('GET /api/v1/payments/{paymentId}/refunds/{refundId}', api(`/payments/${refunded.id}/refunds/${refund.id}`))
  await call('POST /api/v1/payments/{paymentId}/return', api(`/payments/${returned.id}/return`), { key: 'example-return-0001', body: { reason: 'requested_by_holder' } })
  await until('the return answered by the rail', async () => (await read(api(`/payments/${returned.id}`))).status === 'returned')

  // Pricing: what is in force, each price set anew, and a merchant's exceptions.
  await call('GET /api/v1/pricing', api('/pricing'))
  await call('POST /api/v1/pricing/agent', api('/pricing/agent'), {
    body: { legalName: MARKETPLACE, nit: '999000111-4', address: 'Calle 10 # 00-00, oficina 102 (synthetic address)', city: 'Medellín' },
  })
  await call('POST /api/v1/pricing/fee', api('/pricing/fee'), { body: { rail: 'instant', rate: 1300, fixedAmount: 30_000, minimumAmount: 50_000, maximumAmount: 5_000_000, enabled: true } })
  await call('POST /api/v1/pricing/vat', api('/pricing/vat'), { body: { rate: 19_000 } })
  await call('POST /api/v1/pricing/release', api('/pricing/release'), { body: { delaySeconds: 172_800, enabled: true } })
  const rule = await call('POST /api/v1/pricing/withholdings', api('/pricing/withholdings'), { body: { name: 'Example withholding of industry and commerce tax', tax: 'ica', rate: 700, enabled: true } })
  await call('POST /api/v1/pricing/withholdings/{ruleId}/versions', api(`/pricing/withholdings/${rule.id}/versions`), { body: { name: 'Example withholding of industry and commerce tax', rate: 966, enabled: true } })
  await call('GET /api/v1/wallets/{walletId}/pricing', api(`/wallets/${flowers.id}/pricing`))
  await call('POST /api/v1/wallets/{walletId}/pricing/fee', api(`/wallets/${flowers.id}/pricing/fee`), { body: { rail: 'instant', rate: 1000, fixedAmount: 0, enabled: true } })
  await call('POST /api/v1/wallets/{walletId}/pricing/release', api(`/wallets/${flowers.id}/pricing/release`), { body: { delaySeconds: 259_200, enabled: true } })

  // Payouts: a destination, a payout sent in a batch and paid, another cancelled, and a destination deactivated.
  const bank = (await call('GET /api/v1/payouts/banks', api('/payouts/banks'))).items[0]
  await call('GET /api/v1/wallets/{walletId}/payout-destinations', api(`/wallets/${cafe.id}/payout-destinations`))
  const destination = await call('POST /api/v1/wallets/{walletId}/payout-destinations', api(`/wallets/${cafe.id}/payout-destinations`), {
    key: 'example-destination-0001',
    body: { bankCode: bank.code, accountType: 'savings', accountNumber: '9990004242' },
  })
  const payout = await call('POST /api/v1/payouts', api('/payouts'), { key: 'example-payout-0001', body: { walletId: cafe.id, destinationId: destination.id, amount: 25_000_000 } })
  const later = await call('POST /api/v1/payouts', api('/payouts'), { key: 'example-payout-0002', record: false, body: { walletId: cafe.id, destinationId: destination.id, amount: 3_000_000 } })
  await call('POST /api/v1/payouts/{payoutId}/cancel', api(`/payouts/${later.id}/cancel`))
  await call('GET /api/v1/payouts/{payoutId}', api(`/payouts/${payout.id}`))
  const cut = await call('POST /api/v1/payouts/batches', api('/payouts/batches'))
  const batch = cut.items.find((item) => item.currency === 'COP') ?? cut.items[0]
  await until('the batch sent to the bank', async () => (await read(api(`/payouts/batches/${batch.id}`))).batch.status === 'sent')
  await simulator('POST', '/bank/day-closes')
  await until('the bank answering the batch', async () => (await read(api(`/payouts/batches/${batch.id}`))).batch.status === 'answered')
  await call('GET /api/v1/payouts', api('/payouts?limit=2'))
  await call('GET /api/v1/payouts/batches', api('/payouts/batches?limit=2'))
  await call('GET /api/v1/payouts/batches/{batchId}', api(`/payouts/batches/${batch.id}`))
  await call('GET /api/v1/payouts/batches/{batchId}/file', api(`/payouts/batches/${batch.id}/file`))
  const spare = await call('POST /api/v1/wallets/{walletId}/payout-destinations', api(`/wallets/${cafe.id}/payout-destinations`), {
    key: 'example-destination-0002',
    record: false,
    body: { bankCode: bank.code, accountType: 'checking', accountNumber: '9990004343' },
  })
  await call('POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate', api(`/wallets/${cafe.id}/payout-destinations/${spare.id}/deactivate`))

  // Reconciliation: the rail's files, the differences the demo left open, and each decision on a proposal.
  await call('POST /api/v1/reconciliation/mailbox/read', api('/reconciliation/mailbox/read'))
  await call('GET /api/v1/reconciliation/settlement-files', api('/reconciliation/settlement-files?limit=2'))
  await call('GET /api/v1/reconciliation/differences', api('/reconciliation/differences?limit=2'))
  const open = (await read(api('/reconciliation/differences?status=open&limit=50'))).items
  const waiting = []
  for (const difference of open) {
    const detail = await read(api(`/reconciliation/differences/${difference.id}`))
    waiting.push({ difference, pending: detail.adjustments.find((item) => item.status === 'pending') })
  }
  const proposed = waiting.find(({ pending }) => pending !== undefined)
  const [toWithdraw, toReject] = waiting.filter(({ pending }) => pending === undefined).map(({ difference }) => difference)
  if (proposed === undefined || toReject === undefined) throw new Error('the demo did not leave the differences the examples act on')
  await call('GET /api/v1/reconciliation/settlement-files/{fileId}', api(`/reconciliation/settlement-files/${proposed.difference.fileId}`))
  await call('GET /api/v1/reconciliation/settlement-files/{fileId}/content', api(`/reconciliation/settlement-files/${proposed.difference.fileId}/content`))
  await call('GET /api/v1/reconciliation/differences/{differenceId}', api(`/reconciliation/differences/${proposed.difference.id}`))
  await call('POST /api/v1/reconciliation/adjustments/{adjustmentId}/approve', api(`/reconciliation/adjustments/${proposed.pending.id}/approve`), {
    key: 'example-approve-0001',
    body: { note: 'Checked against the settlement file of the day: the rail carries this payment twice.' },
  })
  await call('GET /api/v1/reconciliation/adjustments/{adjustmentId}', api(`/reconciliation/adjustments/${proposed.pending.id}`))
  const withdrawn = await call('POST /api/v1/reconciliation/differences/{differenceId}/adjustments', api(`/reconciliation/differences/${toWithdraw.id}/adjustments`), {
    key: 'example-propose-0001',
    body: { note: 'The ledger and the rail disagree on this payment: record what the settlement file says.' },
  })
  await call('POST /api/v1/reconciliation/adjustments/{adjustmentId}/withdraw', api(`/reconciliation/adjustments/${withdrawn.id}/withdraw`), { key: 'example-withdraw-0001', body: {} })
  // Whoever proposes does not decide, nor does the person whose token proposed: the demo's operator proposes this one.
  // The events of each step reach the webhooks before the next step's, so the newest deliveries are the same each time:
  // their consumer reads the partitions of a topic in no fixed order.
  await caughtUp()
  const operatorSession = session()
  await send('GET', api('/auth/csrf'), { as: operatorSession })
  await send('POST', api('/auth/login'), { as: operatorSession, body: { email: 'operator@example.com', password: 'password' } })
  const rejected = await call('POST /api/v1/reconciliation/differences/{differenceId}/adjustments', api(`/reconciliation/differences/${toReject.id}/adjustments`), {
    as: operatorSession,
    key: 'example-propose-0002',
    record: false,
    body: { note: 'Record what the settlement file carries.' },
  })
  await caughtUp()
  await call('POST /api/v1/reconciliation/adjustments/{adjustmentId}/reject', api(`/reconciliation/adjustments/${rejected.id}/reject`), {
    key: 'example-reject-0001',
    body: { note: 'The bank statement does not show this payment: ask the rail first.' },
  })
  await call('GET /api/v1/reconciliation/proof', api('/reconciliation/proof'))

  // Webhooks: a destination made, paused, resumed, its secret rotated, and disabled; the demo destination's deliveries.
  const types = (await call('GET /api/v1/webhooks/event-types', api('/webhooks/event-types'))).items
  const demoHook = (await call('GET /api/v1/webhooks', api('/webhooks'))).items[0]
  const hook = await call('POST /api/v1/webhooks', api('/webhooks'), {
    key: 'example-webhook-0001',
    body: { url: `${RECEIVERS}/reference-examples`, description: 'Payouts, for the accounting team in Medellín', eventTypes: types.map((item) => item.type).filter((type) => type.startsWith('payout')) },
  })
  await call('GET /api/v1/webhooks/{webhookId}', api(`/webhooks/${hook.id}`))
  await call('POST /api/v1/webhooks/{webhookId}/pause', api(`/webhooks/${hook.id}/pause`))
  await call('POST /api/v1/webhooks/{webhookId}/resume', api(`/webhooks/${hook.id}/resume`))
  await call('POST /api/v1/webhooks/{webhookId}/secret', api(`/webhooks/${hook.id}/secret`))
  await call('POST /api/v1/webhooks/{webhookId}/disable', api(`/webhooks/${hook.id}/disable`))
  // Every event published so far made its delivery, and every delivery was attempted: the newest are the same each time.
  await caughtUp()
  const delivered = await until('the demo destination\'s deliveries settled', async () => {
    const page = await read(api(`/webhooks/${demoHook.id}/deliveries?limit=50`))
    return page.items.length > 0 && page.items.every((item) => item.status !== 'pending') ? page.items : undefined
  })
  await call('GET /api/v1/webhooks/{webhookId}/deliveries', api(`/webhooks/${demoHook.id}/deliveries?limit=2`))
  await call('GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}', api(`/webhooks/${demoHook.id}/deliveries/${delivered[0].id}`))
  await call('POST /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}/resend', api(`/webhooks/${demoHook.id}/deliveries/${delivered[0].id}/resend`))

  // Seals: what waits, a seal made now, the chain and its check.
  await call('GET /api/v1/seals/status', api('/seals/status'))
  const sealed = await call('POST /api/v1/seals', api('/seals'))
  await call('GET /api/v1/seals', api('/seals?limit=2'))
  const number = sealed.created[0]?.number ?? (await read(api('/seals?limit=1'))).items[0].number
  await call('GET /api/v1/seals/{number}', api(`/seals/${number}`))
  await call('GET /api/v1/seals/verification', api('/seals/verification'))

  // Reports: from the start of the recording's hour, which holds the demo data and the recording, once every event has
  // reached its consumers, so that the statement's projection is complete.
  await caughtUp()
  const from = new Date(SLOT).toISOString().replace('.000Z', 'Z')
  await call('GET /api/v1/reports/statement', api(`/reports/statement?walletId=${cafe.id}&from=${from}&limit=3`))
  await call('GET /api/v1/reports/statement.csv', api(`/reports/statement.csv?walletId=${cafe.id}&from=${from}`))
  await call('GET /api/v1/reports/trial-balance', api(`/reports/trial-balance?currency=COP&from=${from}`))
  await call('GET /api/v1/reports/trial-balance.csv', api(`/reports/trial-balance.csv?currency=COP&from=${from}`))
  await call('GET /api/v1/reports/merchant-settlement', api(`/reports/merchant-settlement?walletId=${flowers.id}&from=${from}`))
  await call('GET /api/v1/reports/merchant-settlement.csv', api(`/reports/merchant-settlement.csv?walletId=${flowers.id}&from=${from}`))
  await call('GET /api/v1/reports/withholding-summary', api(`/reports/withholding-summary?walletId=${flowers.id}&year=${new Date(SLOT - MEDELLIN).getUTCFullYear()}`))

  // The dashboard and the invariants (the system's health was recorded on the quiet stack, before the demo data).
  await call('GET /api/v1/attention', api('/attention'))
  await call('GET /api/v1/movements/activity', api('/movements/activity'))
  await call('POST /api/v1/invariants/evaluations', api('/invariants/evaluations'))
  await until('the invariants evaluated', async () => (await read(api('/invariants'))).evaluation?.runningSince == null)
  await call('GET /api/v1/invariants', api('/invariants'))

  // The errors a client meets most: a field that is not valid, a permission the token lacks, an idempotency key sent
  // again with another request, and funds that are not there.
  await call('POST /api/v1/accounts', api('/accounts'), { wanted: [400], body: { code: '', name: 'Petty cash, Laureles branch', kind: 'posting', parentId: expenses.id } })
  await call('GET /api/v1/accounts', api('/accounts'), { as: { token: reader.secret }, wanted: [403] })
  await call('POST /api/v1/entries', api('/entries'), {
    key: 'example-entry-0001',
    wanted: [422],
    body: {
      description: 'Coffee supplies for the Laureles branch, paid from the bank',
      lines: [
        { accountId: supplies.id, side: 'debit', amount: 9_900_000, currency: 'COP' },
        { accountId: system('payout_bank').id, side: 'credit', amount: 9_900_000, currency: 'COP' },
      ],
    },
  })
  await call('POST /api/v1/entries', api('/entries'), {
    key: 'example-entry-0002',
    wanted: [422],
    body: {
      description: 'A transfer larger than what the café holds',
      lines: [
        { accountId: cafe.account.id, side: 'debit', amount: 100_000_000_000, currency: 'COP' },
        { accountId: system('rail_clearing').id, side: 'credit', amount: 100_000_000_000, currency: 'COP' },
      ],
    },
  })

  // The rail's own operations: only the rail calls them, each message signed; unsigned, they are refused.
  const unsigned = '<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"/>'
  for (const operation of ['POST /rail/v1/transfers', 'POST /rail/v1/status-reports']) {
    await call(operation, operation.split(' ')[1], { wanted: [400, 401], body: unsigned })
    reasons.set(operation, 'Only the simulated instant-payment rail calls it, with an ISO 20022 message signed by one of its participants; the example is an unsigned message, refused.')
  }

  // Last, the newcomer signs out.
  await call('POST /api/v1/auth/logout', api('/auth/logout'), { as: newcomer })
  if (Math.floor(Date.now() / HOUR) * HOUR !== SLOT) {
    throw new Error('the recording crossed a whole hour, which splits its hourly figures: run make examples again')
  }
}

/**
 * The phase quiet: the system's health on the stack before the demo data, when no event has been published yet, so that
 * each partition's offsets are the same in every recording. A person registers an organization of the demo's own kind for
 * it, and asks once the worker has measured every consumer and every job.
 */
async function quiet() {
  const person = session()
  await send('GET', api('/auth/csrf'), { as: person })
  const registered = await send('POST', api('/auth/register'), {
    as: person,
    body: { displayName: 'Mariana Ospina', email: 'mariana.ospina@example.com', organizationName: 'Demo Operations Laureles SAS', password: 'a quiet example passphrase from Laureles' },
  })
  const organization = registered.body?.organizations?.[0]?.id
  if (registered.status !== 201 || organization === undefined) throw new Error(`registering for the quiet stack answered ${registered.status}`)
  // Its invariants evaluated now, whether or not the worker's first evaluation came before the organization.
  const evaluation = await send('POST', api('/invariants/evaluations'), { as: person, organization })
  if (evaluation.status < 200 || evaluation.status > 299) throw new Error(`evaluating the quiet organization answered ${evaluation.status}`)
  await until('the quiet stack measured', async () => {
    const health = (await send('GET', api('/health'), { as: person, organization })).body
    return health?.outbox?.pending === 0 && health.consumers.length > 0 && health.consumers.every((consumer) => consumer.lag === 0)
      && health.jobs.every((job) => !job.enabled || (job.pending === 0 && job.lastSucceededAt !== null))
      && health.invariants?.notEvaluated === 0 && health.invariants?.evaluatedAt != null
  })
  await call('GET /api/v1/health', api('/health'), { as: person, organization })
}

// --- the same files, recording after recording ----------------------------------------------------------------------------------

const UUID = /\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b/g
const HASH = /\b[0-9a-f]{64}\b/g
const HEX_32 = /\b[0-9a-f]{32}\b/g
const SPAN = /\b(00-[0-9a-f]{32}-)([0-9a-f]{16})(-[0-9a-f]{2})\b/g
const INSTANT = /\b\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})/g
const DATE = /\b(\d{4})-(\d{2})-(\d{2})\b(?!T)/g
const FIXED = Date.parse('2026-12-02T15:00:00Z')
const FIXED_MIDNIGHT = Date.parse('2026-12-02T05:00:00Z')
const LOADING = FIXED + 5 * 60_000
const CALLS = FIXED + 10 * 60_000
const CALL_STEP = 5000
const DEMO_FIXED = /^019ac7a0-0000-7000-8000-/
// Instants a job or a consumer measured in the background: they say when it last ran, not when the call was made, and
// become the hour's last second.
const MEASURED = new Set(['measuredAt', 'lagMeasuredAt', 'lastSucceededAt', 'lastFailedAt', 'lastUsedAt'])
// A webhook delivery's own instants, made in the background once its event is published: they become its event's.
const DELIVERY_INSTANTS = ['createdAt', 'lastAttemptAt', 'deliveredAt', 'failedAt']
// An age the answer counts from an instant of the same object, in seconds.
const AGES = { oldestWaitingSeconds: 'oldestWaitingAt', oldestPendingAgeSeconds: 'oldestPendingAt' }
// Durations the system measured in the background, which no two recordings share (how late a difference closed, how
// long a delivery's attempt took): they become these, in milliseconds.
const DURATIONS = { lateByMs: 2000, durationMs: 10 }
// Key values the ledger draws at random: a merchant code becomes 10 fixed digits.
const DRAWN = 'merchant_code'
const SECRETS = new Set(['secret'])
const CURSORS = new Set(['nextCursor'])
const iso = (at) => new Date(at).toISOString().replace('.000Z', 'Z')

/** Every string of a value, keys and members alike, passed to the visitor with the member it is in. */
function visit(value, visitor, member) {
  if (typeof value === 'string') return visitor(value, member)
  if (Array.isArray(value)) return value.map((item) => visit(item, visitor, member))
  if (value !== null && typeof value === 'object') {
    return Object.fromEntries(Object.entries(value).map(([key, item]) => [visitor(key, undefined), visit(item, visitor, key)]))
  }
  return value
}

/** A delivery's own instants become its event's (DELIVERY_INSTANTS), before anything else is normalized. */
function deliveriesAtTheirEvents(value) {
  if (Array.isArray(value)) return value.map(deliveriesAtTheirEvents)
  if (value === null || typeof value !== 'object') return value
  const out = Object.fromEntries(Object.entries(value).map(([key, item]) => [key, deliveriesAtTheirEvents(item)]))
  if (typeof out.eventOccurredAt === 'string') {
    for (const member of DELIVERY_INSTANTS) if (typeof out[member] === 'string') out[member] = out.eventOccurredAt
  }
  // A delivery with its attempts: those the worker made by itself began at its event's instant too; a manual one, which a
  // resend asked for, keeps its own.
  const occurred = out.delivery?.eventOccurredAt
  if (typeof occurred === 'string' && Array.isArray(out.attempts)) {
    out.attempts = out.attempts.map((attempt) => (attempt.manual === false && typeof attempt.startedAt === 'string' ? { ...attempt, startedAt: occurred } : attempt))
  }
  return out
}

/** The durations measured in the background, fixed (DURATIONS); and each value drawn at random, gathered in drawn. */
function measuredAndDrawn(value, drawn) {
  if (Array.isArray(value)) return value.map((item) => measuredAndDrawn(item, drawn))
  if (value === null || typeof value !== 'object') return value
  const out = Object.fromEntries(Object.entries(value).map(([key, item]) => [key, measuredAndDrawn(item, drawn)]))
  for (const [member, fixed] of Object.entries(DURATIONS)) if (typeof out[member] === 'number') out[member] = fixed
  if (out.type === DRAWN && typeof out.value === 'string' && !drawn.has(out.value)) {
    drawn.set(out.value, `90000000${String(drawn.size + 1).padStart(2, '0')}`)
  }
  return out
}

/** Each age counted again from the normalized instants: from the one it counts from to the answer's, in whole seconds. */
function agesAgain(value, answeredAt) {
  if (Array.isArray(value)) return value.map((item) => agesAgain(item, answeredAt))
  if (value === null || typeof value !== 'object') return value
  const out = Object.fromEntries(Object.entries(value).map(([key, item]) => [key, agesAgain(item, answeredAt)]))
  for (const [age, since] of Object.entries(AGES)) {
    if (typeof out[age] === 'number' && typeof out[since] === 'string') out[age] = Math.max(0, Math.round((answeredAt - Date.parse(out[since])) / 1000))
  }
  return out
}

function normalized(files) {
  const drawn = new Map()
  const prepared = measuredAndDrawn(deliveriesAtTheirEvents(files), drawn)
  const sent = []
  for (const group of Object.values(prepared)) for (const list of Object.values(group.examples)) for (const example of list) sent.push(example.at)
  // The calls of the recording, in the order they were sent: an instant of the recording falls in the last one sent
  // before it. Those sent before the demo data (the quiet stack's) rank with the instants before it.
  const calls = sent.filter((at) => at >= BEGAN).sort((one, other) => one - other)
  const first = calls[0] ?? Number.POSITIVE_INFINITY
  const ended = Date.now()
  const instants = new Set(sent)
  visit(prepared, (text, member) => {
    if (!MEASURED.has(member)) for (const [found] of text.matchAll(INSTANT)) instants.add(Date.parse(found))
    return text
  })
  const whole = (at) => (at - SLOT) % HOUR === 0
  const midnight = (at) => (at - MEDELLIN) % DAY === 0
  const before = [...instants]
    .filter((at) => at < BEGAN && !whole(at) && !midnight(at) && Math.abs(at - SLOT) < 6 * HOUR)
    .sort((one, other) => one - other)
  const rank = new Map(before.map((at, index) => [at, index + 1]))
  /** The fixed instant of one of the demo data's loading, of the recording, or of the six hours before; or undefined. */
  const placed = (at) => {
    if (at >= BEGAN && at < first) return LOADING
    if (at >= first && at <= ended) {
      let call = 0
      while (call + 1 < calls.length && calls[call + 1] <= at) call += 1
      return CALLS + call * CALL_STEP
    }
    return rank.has(at) ? FIXED + rank.get(at) * 1000 : undefined
  }
  const anchors = [...instants].filter((at) => !whole(at) && !midnight(at) && placed(at) !== undefined)
  /** The placed instant nearest to this one that it is a whole number of minutes from (an expiry, a period's end). */
  const anchorOf = (at) => {
    let found
    for (const other of anchors) if ((at - other) % 60_000 === 0 && (found === undefined || Math.abs(at - other) < Math.abs(at - found))) found = other
    return found
  }
  const far = [...instants]
    .filter((at) => !whole(at) && !midnight(at) && placed(at) === undefined && anchorOf(at) === undefined)
    .sort((one, other) => one - other)
  const slotRank = new Map()
  for (const at of far) {
    const slot = Math.floor((at - SLOT) / HOUR)
    const ranks = slotRank.get(slot) ?? new Map()
    ranks.set(at, ranks.size + 1)
    slotRank.set(slot, ranks)
  }
  const recordingDay = Math.floor((SLOT - MEDELLIN) / DAY)
  const recordingYear = new Date(SLOT - MEDELLIN).getUTCFullYear()
  const fixedOf = (at) => {
    if (midnight(at)) {
      const local = new Date(at - MEDELLIN)
      if (local.getUTCMonth() === 0 && local.getUTCDate() === 1) return Date.UTC(2026 + local.getUTCFullYear() - recordingYear, 0, 1) + MEDELLIN
      return FIXED_MIDNIGHT + (Math.floor((at - MEDELLIN) / DAY) - recordingDay) * DAY
    }
    if (whole(at)) return FIXED + (at - SLOT)
    const here = placed(at)
    if (here !== undefined) return here
    const anchor = anchorOf(at)
    if (anchor !== undefined) return placed(anchor) + (at - anchor)
    const slot = Math.floor((at - SLOT) / HOUR)
    return FIXED + slot * HOUR + slotRank.get(slot).get(at) * 1000
  }
  const instant = (text, member) => iso(MEASURED.has(member) ? FIXED + HOUR - 1000 : fixedOf(Date.parse(text)))
  const date = (year, month, day) => {
    if ((month === '01' && day === '01') || (month === '12' && day === '31')) return `${2026 + Number(year) - recordingYear}-${month}-${day}`
    const days = Math.round(Date.parse(`${year}-${month}-${day}T00:00:00Z`) / DAY) - recordingDay
    return new Date(FIXED_MIDNIGHT - MEDELLIN + days * DAY).toISOString().slice(0, 10)
  }
  const numbered = (seen, found, fake) => {
    if (!seen.has(found)) seen.set(found, fake(seen.size + 1))
    return seen.get(found)
  }
  const [identifiers, hashes, hexadecimal, spans, secrets, cursors] = [new Map(), new Map(), new Map(), new Map(), new Map(), new Map()]
  const normalize = (value) => visit(value, (text, member) => {
    if (SECRETS.has(member) && text !== '') {
      const fake = (number) => (text.startsWith('plt_') ? `plt_EXAMPLE-not-a-real-token-${number}` : `EXAMPLE-not-a-real-webhook-secret-${number}`).padEnd(text.length, '0')
      return numbered(secrets, text, fake)
    }
    if (member === 'prefix' && text.startsWith('plt_')) return 'plt_EXAMPLE'
    if (CURSORS.has(member) && text !== '') return numbered(cursors, text, (number) => `EXAMPLE-cursor-${number}`)
    let said = text
    for (const [found, fixed] of drawn) said = said.replaceAll(found, fixed)
    said = said.replace(UUID, (found) => (DEMO_FIXED.test(found) ? found : numbered(identifiers, found, (number) => `019ae000-0000-7000-8000-${String(number).padStart(12, '0')}`)))
    said = said.replace(HASH, (found) => numbered(hashes, found, (number) => `${String(number).padStart(4, '0')}${'e'.repeat(60)}`))
    said = said.replace(HEX_32, (found) => numbered(hexadecimal, found, (number) => `${String(number).padStart(4, '0')}${'d'.repeat(28)}`))
    said = said.replace(SPAN, (_, lead, span, tail) => `${lead}${numbered(spans, span, (number) => `${String(number).padStart(4, '0')}${'c'.repeat(12)}`)}${tail}`)
    said = said.replace(INSTANT, (found) => instant(found, member))
    return said.replace(DATE, (_, year, month, day) => date(year, month, day))
  })
  const out = {}
  for (const [group, { examples: byOperation, reasons }] of Object.entries(prepared)) {
    const kept = {}
    for (const [operation, list] of Object.entries(byOperation)) {
      kept[operation] = list.map(({ at, request, response }) => {
        const shown = { request: normalize(request), response: normalize(response) }
        if (shown.response.body !== undefined) shown.response.body = agesAgain(shown.response.body, placed(at))
        return shown
      })
    }
    out[group] = { examples: kept, reasons: normalize(reasons) }
  }
  return out
}

// --- the files --------------------------------------------------------------------------------------------------------------

/** The examples and reasons of each resource, by its tag, in the document's order of operations. */
function grouped() {
  const groups = {}
  for (const [key, operation] of operations) {
    const group = operation.tags?.[0] ?? 'Other'
    groups[group] ??= { examples: {}, reasons: {} }
    if (examples.has(key)) groups[group].examples[key] = examples.get(key)
    if (reasons.has(key)) groups[group].reasons[key] = reasons.get(key)
  }
  return Object.fromEntries(Object.keys(groups).sort().map((name) => [name, groups[name]]))
}

function write(folder, files) {
  mkdirSync(folder, { recursive: true })
  for (const [name, content] of Object.entries(files)) {
    writeFileSync(`${folder}/${name.toLowerCase().replace(/[^a-z0-9]+/g, '-')}.json`, `${JSON.stringify(content, null, 2)}\n`)
  }
}

try {
  if (PHASE === 'quiet') {
    await quiet()
    mkdirSync(RAW ?? '/raw', { recursive: true })
    writeFileSync(QUIET, `${JSON.stringify([...examples], null, 2)}\n`)
    console.log("   the system's health, on the quiet stack")
    process.exit(0)
  }
  if (!existsSync(QUIET)) throw new Error("the quiet stack's health was not recorded first: make examples records it")
  const quietOnes = JSON.parse(readFileSync(QUIET, 'utf8'))
  if (!quietOnes.every(([, list]) => list.every(({ at }) => at < BEGAN && BEGAN - at < HOUR))) {
    throw new Error("the quiet stack's health is not this recording's: run make examples again")
  }
  for (const [operation, list] of quietOnes) examples.set(operation, list)
  await record()
  const files = grouped()
  if (RAW !== undefined) write(RAW, files)
  write(OUT, normalized(files))
  const missing = [...operations.keys()].filter((key) => !examples.has(key) && !reasons.has(key))
  console.log(`   ${[...examples.values()].flat().length} examples of ${examples.size} operations, ${reasons.size} with a reason; ${missing.length} with neither${missing.length > 0 ? `: ${missing.join(', ')}` : ''}`)
} catch (failure) {
  console.error(`The examples: ${failure.message}`)
  process.exitCode = 1
}
