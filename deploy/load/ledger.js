// What the load's scripts share (make load, docs/performance/README.md, ADR 256, 257): the organizations and the wallets a
// run moves money between, the operations, and the thresholds. k6 runs it, through the same API as any other client, with
// an API token of each organization; nothing here reaches into the database.
//
// Every figure the scripts take from outside comes in the environment, given by deploy/load/load.sh:
//   LOAD_RUN      the run's name, which starts each of its idempotency keys;
//   LOAD_RATE     requests a second, and LOAD_DURATION, for how long;
//   LOAD_RETRIES  how many times a request the server did not answer, or answered with an error of its own, is sent again
//                 with the same key, as a client that does not know what happened does: none, unless a fault is provoked;
//   LOAD_TIMEOUT  how long a client waits for an answer (k6's own minute, by default), and LOAD_PATIENCE, how many seconds
//                 of unanswered requests k6 may keep waiting at once before it offers no more;
//   LOAD_LEDGER   the summary of a run that prepared the organizations, to use them again instead of making new ones;
//   LOAD_WEBHOOKS on, for each organization to have its events told to a test receiver of the simulator's;
//   MONEY_*       the product's objectives, read from the rules Prometheus evaluates (deploy/observability/rules).

import http from 'k6/http'
import exec from 'k6/execution'
import { sleep } from 'k6'
import { Counter, Trend } from 'k6/metrics'

export const API = __ENV.LEDGER_API || 'http://api:8080'
export const SIMULATOR = __ENV.LEDGER_SIMULATOR || 'http://simulator:8080'
export const RATE = Number(__ENV.LOAD_RATE || 20)
export const DURATION = __ENV.LOAD_DURATION || '30s'
const RUN = __ENV.LOAD_RUN || 'load'
const RETRIES = Number(__ENV.LOAD_RETRIES || 0)
const TIMEOUT = __ENV.LOAD_TIMEOUT || '60s'
const PATIENCE = Number(__ENV.LOAD_PATIENCE || 2)
const ORGANIZATIONS = Number(__ENV.LOAD_ORGANIZATIONS || 4)
const CUSTOMERS = Number(__ENV.LOAD_CUSTOMERS || 100)
const PREPARED = __ENV.LOAD_LEDGER ? JSON.parse(open(__ENV.LOAD_LEDGER)).setup_data : undefined

/** What became of each operation, as the client saw it at the end of its attempts. */
const answered = new Counter('operations_answered')
const refused = new Counter('operations_refused')
const unanswered = new Counter('operations_unanswered')
/** How long the client waited for an operation's answer, its attempts and the waits between them included. */
const waited = new Trend('operation_duration', true)

/** The objectives of the operations that move money: what k6 fails the run on. */
export const thresholds = {
  // money-availability: of the operations that move money, those answered without an error. A refusal counts too: this
  // load asks for nothing the product should refuse.
  'http_req_failed{kind:money}': [`rate<=${(1 - Number(__ENV.MONEY_AVAILABILITY || 0.999)).toFixed(6)}`],
  // money-latency: of those that moved money, those answered within the objective's time.
  'http_req_duration{kind:money}': [
    `p(${Number(__ENV.MONEY_LATENCY || 0.99) * 100})<=${Number(__ENV.MONEY_LATENCY_SECONDS || 0.5) * 1000}`,
  ],
}

/** The options every script starts from. */
export const base = {
  batch: 20,
  batchPerHost: 20,
  setupTimeout: '3m',
  // The API's two instances share one name: each new connection takes the next of them.
  dns: { ttl: '1s', select: 'roundRobin', policy: 'onlyIPv4' },
  summaryTrendStats: ['count', 'avg', 'min', 'med', 'p(95)', 'p(99)', 'max'],
  systemTags: ['status', 'method', 'name', 'scenario', 'error_code', 'expected_response'],
  thresholds,
}

// Of each hundred requests of the mixed load: seventy transfers between wallets, five holds and their five captures, five
// payouts, ten payments sent through the simulated rail, and five reads of a wallet or of its movements.
const SHARES = { transfers: 0.7, captures: 0.05, payouts: 0.05, payments: 0.1, reads: 0.05 }

/** One k6 scenario for each kind of operation of the mixed load, each with its share of the arrivals. */
export function mixed(shape) {
  const scenarios = {}
  for (const [name, share] of Object.entries(SHARES)) {
    scenarios[name] = { ...shape(share), exec: name }
  }
  return scenarios
}

/**
 * Arrivals at a rate that does not wait for the answers (an open load): a slow answer delays no other request, so it
 * shows in the figures instead of lowering the load that measures it.
 */
export function constant(rate, duration, startTime) {
  return (share) => ({
    executor: 'constant-arrival-rate',
    rate: perMinute(rate * share),
    timeUnit: '1m',
    duration,
    ...(startTime === undefined ? {} : { startTime }),
    ...users(rate * share),
  })
}

/** The same kind of arrivals, whose rate changes over the stages given as [duration, requests a second]. */
export function ramping(start, stages) {
  return (share) => ({
    executor: 'ramping-arrival-rate',
    startRate: perMinute(start * share),
    timeUnit: '1m',
    stages: stages.map(([duration, rate]) => ({ duration, target: perMinute(rate * share) })),
    ...users(Math.max(...stages.map(([, rate]) => rate)) * share),
  })
}

function perMinute(rate) {
  return Math.max(1, Math.round(rate * 60))
}

/**
 * Enough virtual users, ready from the start, for answers of half a second, and for answers of LOAD_PATIENCE seconds before
 * k6 leaves a request out: k6 makes a new one in the middle of a load slowly, and would leave out requests that the product
 * answers within its objective.
 */
function users(rate) {
  const ready = Math.ceil(rate / 2) + 10
  return { preAllocatedVUs: ready, maxVUs: Math.max(ready, Math.ceil(rate * PATIENCE) + 10), gracefulStop: '30s' }
}

/** The organizations of the run, with their wallets funded: k6's setup, before any load. */
export function prepare() {
  if (PREPARED !== undefined) return PREPARED
  const organizations = []
  for (let number = 0; number < ORGANIZATIONS; number++) {
    organizations.push(organization(number))
  }
  return { organizations }
}

function organization(number) {
  const jar = new http.CookieJar()
  const name = `Load ${RUN} ${number}`
  const session = (method, path, body, id) => {
    const cookies = jar.cookiesForURL(`${API}/api/v1/`)
    const csrf = (cookies['__Host-XSRF-TOKEN'] || cookies['XSRF-TOKEN'] || [])[0]
    const headers = { 'Content-Type': 'application/json' }
    if (csrf !== undefined) headers['X-XSRF-TOKEN'] = csrf
    if (id !== undefined) headers['Organization-Id'] = id
    return http.request(method, API + path, body === undefined ? null : JSON.stringify(body), { jar, headers })
  }
  expect(session('GET', '/api/v1/auth/csrf'), 204)
  const registered = expect(
    session('POST', '/api/v1/auth/register', {
      email: `load-${RUN}-${number}@example.test`.toLowerCase(),
      displayName: 'Synthetic person',
      password: 'password-of-a-load',
      organizationName: name,
    }),
    201,
  ).json()
  const id = registered.organizations.find((candidate) => candidate.name === name).id
  expect(session('GET', '/api/v1/auth/csrf'), 204)
  const scopes = expect(session('GET', '/api/v1/organization/tokens/scopes', undefined, id), 200).json().grantable
  const { secret } = expect(session('POST', '/api/v1/organization/tokens', { name: 'load', scopes }, id), 201).json()

  const ledger = { id, authorization: `Bearer ${secret}` }
  const bank = expect(get(ledger, '/api/v1/accounts'), 200)
    .json()
    .items.find((account) => account.purpose === 'payout_bank' && account.currency === 'COP')
  ledger.bank = bank.id
  ledger.customers = wallets(ledger, 'customer', CUSTOMERS)
  all(
    ledger,
    ledger.customers.map((wallet, index) => [
      '/api/v1/entries',
      entry('Load funding', ledger.bank, wallet.account, 2_000_000_000),
      `${RUN}:fund:${number}:${index}`,
    ]),
  )
  // Two merchants that take payments through the rail, and a tenth of the customers with where to be paid out, each with
  // a synthetic document and account number of its own.
  ledger.merchants = wallets(ledger, 'merchant', 2)
  ledger.keys = ledger.merchants.map((merchant, index) => {
    document(ledger, merchant, { type: 'nit', number: ['999000222-3', '999000333-2'][index] })
    return mobileKey(ledger, merchant)
  })
  ledger.payers = ledger.customers.slice(0, Math.max(1, Math.floor(CUSTOMERS / 10))).map((wallet, index) => {
    // An identity number of the examples' block, from 9991000000, which nothing draws from (ADR 151); and an account
    // number of ten digits, with an ending that the simulated bank pays.
    document(ledger, wallet, { type: 'cc', number: `999${1_000_000 + index}` })
    const destination = expect(
      post(
        ledger,
        `/api/v1/wallets/${wallet.id}/payout-destinations`,
        { bankCode: '9001', accountType: 'savings', accountNumber: `40${String(10_000 + index)}201` },
        `${RUN}:destination:${number}:${index}`,
      ),
      201,
    ).json()
    return { wallet: wallet.id, destination: destination.id }
  })
  if (__ENV.LOAD_WEBHOOKS === 'on') webhook(ledger)
  return ledger
}

/** A destination for the organization's webhooks of every type: a test receiver of the simulator's, with its secret. */
function webhook(ledger) {
  const name = `load-${ledger.id.slice(-12)}`
  const eventTypes = expect(get(ledger, '/api/v1/webhooks/event-types'), 200)
    .json()
    .items.map(({ type }) => type)
  const body = { url: `http://simulator:8080/webhooks/${name}`, description: 'A test receiver', eventTypes }
  const { secret } = expect(post(ledger, '/api/v1/webhooks', body, `${RUN}:webhook:${name}`), 201).json()
  const receiver = `${SIMULATOR}/api/v1/webhook-receivers/${name}`
  expect(http.put(receiver, JSON.stringify({ secret }), { headers: { 'Content-Type': 'application/json' } }), 200)
}

function wallets(ledger, kind, count) {
  const bodies = []
  for (let index = 0; index < count; index++) {
    const reference = `${kind === 'merchant' ? 'MER' : 'CUS'}-${RUN}-${index}`
    bodies.push([
      '/api/v1/wallets',
      { holder: { kind, externalReference: reference, name: `Synthetic ${kind} ${index}` }, currency: 'COP' },
    ])
  }
  return all(ledger, bodies).map((wallet) => ({ id: wallet.id, account: wallet.account.id }))
}

/** Several writes at once, each answered 201. */
function all(ledger, writes) {
  return http
    .batch(writes.map(([path, body, key]) => ['POST', API + path, JSON.stringify(body), { headers: headers(ledger, key) }]))
    .map((response) => expect(response, 201).json())
}

function document(ledger, wallet, body) {
  const path = `/api/v1/wallets/${wallet.id}/holder/document`
  expect(http.put(API + path, JSON.stringify(body), { headers: headers(ledger) }), 200)
}

// The mobiles this run drew, so that it never draws one twice (ADR 151): the setup draws them all, in one runtime.
const drawnMobiles = new Set()

/**
 * A number from 0 to 2,999,999, every one as likely as another: the 22 high bits of four strong random bytes, drawn again
 * while they say 3,000,000 or more (a modulo of the draw would make some numbers likelier than others). The bytes come in
 * a Uint8Array and are joined here: k6 fills each element of a typed array with one byte, whatever its width, so the
 * elements of a Uint32Array hold 0 to 255 there.
 */
function belowThreeMillion() {
  let drawn
  do {
    const bytes = crypto.getRandomValues(new Uint8Array(4))
    drawn = ((bytes[0] << 24) | (bytes[1] << 16) | (bytes[2] << 8) | bytes[3]) >>> 10
  } while (drawn >= 3_000_000)
  return drawn
}

/**
 * A key of the rail's directory, a synthetic mobile number of the block the tests draw from (ADR 151): drawn from a
 * strong random source, never twice in one run, and drawn again if another run took it.
 */
function mobileKey(ledger, merchant) {
  for (let attempt = 0; attempt < 10; attempt++) {
    let value
    let draws = 0
    do {
      // Out of three million numbers, a hundred draws in a row that this run already holds come from no random source.
      if (++draws > 100) throw new Error('The random source gave a hundred mobiles in a row that this run already holds')
      value = `399${2_000_000 + belowThreeMillion()}`
    } while (drawnMobiles.has(value))
    drawnMobiles.add(value)
    const key = `${RUN}:key:${merchant.id}:${attempt}`
    const answer = post(ledger, `/api/v1/wallets/${merchant.id}/payment-keys`, { type: 'mobile', value }, key)
    if (answer.status === 201) return value
  }
  throw new Error('No mobile key could be registered at the simulated rail')
}

function headers(ledger, key) {
  const all = { 'Content-Type': 'application/json', Authorization: ledger.authorization, 'Organization-Id': ledger.id }
  if (key !== undefined) all['Idempotency-Key'] = `"${key}"`
  return all
}

function get(ledger, path, params = {}) {
  return http.get(API + path, { headers: headers(ledger), ...params })
}

function post(ledger, path, body, key) {
  return http.post(API + path, JSON.stringify(body), { headers: headers(ledger, key) })
}

function expect(response, status) {
  if (response.status !== status) {
    throw new Error(`${response.request.method} ${response.url} answered ${response.status}: ${response.body}`)
  }
  return response
}

export function entry(description, debit, credit, amount) {
  return {
    description,
    lines: [
      { accountId: debit, side: 'debit', amount, currency: 'COP' },
      { accountId: credit, side: 'credit', amount, currency: 'COP' },
    ],
  }
}

/** This iteration's number in its scenario, and the organization it works with. */
export function turn(data) {
  const number = exec.scenario.iterationInTest
  return { number, ledger: data.organizations[number % data.organizations.length] }
}

/** Two different wallets of the organization, spread over all of them. */
export function pair(ledger, number) {
  const count = ledger.customers.length
  const from = (number * 7919) % count
  const to = (from + 1 + ((number * 104_729) % (count - 1))) % count
  return [ledger.customers[from], ledger.customers[to]]
}

/**
 * One operation that moves money: sent, sent again if the run retries, and counted by what its client was told. The
 * objectives judge the kind money.
 */
export function money(ledger, name, path, body, part, kind = 'money') {
  const key = `${RUN}:${exec.scenario.name}:${exec.scenario.iterationInTest}${part === undefined ? '' : `:${part}`}`
  const request = { headers: headers(ledger, key), tags: { name, kind }, timeout: TIMEOUT }
  return attempt(name, () => http.post(API + path, JSON.stringify(body), request))
}

function attempt(name, send) {
  const began = Date.now()
  let response = send()
  for (let again = 0; again < RETRIES && lost(response); again++) {
    sleep(Math.min(1, 0.1 * 2 ** again))
    response = send()
  }
  const tags = { operation: name }
  waited.add(Date.now() - began, tags)
  if (lost(response)) unanswered.add(1, tags)
  else if (response.status >= 400) refused.add(1, tags)
  else answered.add(1, tags)
  return response
}

/** Whether the client does not know what became of its request: no answer, or an error of the server's. */
function lost(response) {
  return response.status === 0 || response.status >= 500
}

export function transfers(data) {
  const { number, ledger } = turn(data)
  const [from, to] = pair(ledger, number)
  money(ledger, 'transfer', '/api/v1/entries', entry('Load transfer', from.account, to.account, 1_000 + (number % 50_000)))
}

export function captures(data) {
  const { number, ledger } = turn(data)
  const [from] = pair(ledger, number)
  const merchant = ledger.merchants[number % ledger.merchants.length]
  const amount = 1_000 + (number % 9_000)
  const held = money(
    ledger,
    'hold',
    '/api/v1/holds',
    { accountId: from.account, amount, currency: 'COP', description: 'Load hold', expiresIn: 3_600 },
    'hold',
  )
  if (held.status !== 201) return
  money(
    ledger,
    'capture',
    `/api/v1/holds/${held.json().id}/capture`,
    { amount, destinations: [{ accountId: merchant.account, amount }] },
    'capture',
  )
}

export function payouts(data) {
  const { number, ledger } = turn(data)
  const payer = ledger.payers[number % ledger.payers.length]
  money(ledger, 'payout', '/api/v1/payouts', {
    walletId: payer.wallet,
    destinationId: payer.destination,
    amount: 100_000 + (number % 100_000),
  })
}

/** A payment another participant of the simulated rail sends to a merchant's key: the rail calls the ledger. */
export function payments(data) {
  const { number, ledger } = turn(data)
  const endToEnd = `${RUN}${number}`.replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(-24).padStart(24, '0')
  const body = JSON.stringify({
    key: { type: 'mobile', value: ledger.keys[number % ledger.keys.length] },
    amount: 10_000 + (number % 90_000),
    payerName: 'Synthetic payer',
    payerAccount: '4012345201',
    endToEndId: `E2E${endToEnd}`,
  })
  const request = { headers: { 'Content-Type': 'application/json' }, tags: { name: 'payment', kind: 'rail' }, timeout: TIMEOUT }
  attempt('payment', () => http.post(`${SIMULATOR}/api/v1/transfers`, body, request))
}

export function reads(data) {
  const { number, ledger } = turn(data)
  const [wallet] = pair(ledger, number)
  const [name, path] =
    number % 2 === 0
      ? ['wallet', `/api/v1/wallets/${wallet.id}`]
      : ['movements', `/api/v1/accounts/${wallet.account}/movements?limit=20`]
  get(ledger, path, { tags: { name, kind: 'read' }, responseType: 'none', timeout: TIMEOUT })
}

/** The run's own summary, for deploy/load/figures.mjs: every metric, and each threshold with whether it held. */
export function handleSummary(data) {
  const file = __ENV.LOAD_SUMMARY
  return file ? { [file]: JSON.stringify(data) } : { stdout: JSON.stringify(data.metrics) }
}
