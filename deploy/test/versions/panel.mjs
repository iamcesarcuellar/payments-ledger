// A screen of the panel opened before a change of version, used again while the change lasts (make test-versions, ADR
// 231): the API switches first, the panel after it, so for a while the panel of the version before forwards to the API
// of the new one. Through the entrance, as a browser, in two steps that the rehearsal runs at two moments of its good
// change:
//   node panel.mjs before   before the change: the panel's page and its script; a person of the check's own, who
//                           registers with an organization of its own; a write, a wallet, and every read the API
//                           publishes without a parameter in its path (docs/api/openapi.json), each answer's status
//                           noted, all through the panel's forwarding of /api. The session's cookies, the organization,
//                           the script's name and the statuses are kept in /state for the second step (inside the
//                           cluster's folder, out of the reports).
//   node panel.mjs after    once the API's change held and the panel's has not: the panel's page and its script again,
//                           the same script as before (the panel of the version before still serves); then, with the
//                           session the API before gave (its cookie and its CSRF token), the same reads and one more
//                           write, through the panel's forwarding, which now reaches the new API. Each read must answer
//                           as it answered before, and none with a server error: a route gone, a session or a token the
//                           new API no longer takes, would show here.
// A request over the API's limit (429) is sent again once the wait its Retry-After names has passed, as the panel's
// user would.
//
// Plain Node, no packages: deploy/test/versions.sh runs it in a one-off container from the pinned Node image on the
// cluster's network, over the entrance's HTTPS. Every name is synthetic.

import { readFileSync, writeFileSync } from 'node:fs'

const PANEL = process.env.LEDGER_PANEL_URL
const API = `${PANEL}/api/v1`
const STATE = '/state/session.json'
const step = process.argv[2]
const cookies = new Map()

/** One request with the session's cookies, its CSRF token and, when given, the organization. */
async function call(method, url, { body, organization } = {}) {
  for (let attempt = 1; ; attempt++) {
    const answer = await callOnce(method, url, { body, organization })
    if (answer.status !== 429 || attempt === 10) return answer
    await new Promise((resolve) => setTimeout(resolve, Math.max(1, Number(answer.retryAfter ?? '1')) * 1000))
  }
}

async function callOnce(method, url, { body, organization }) {
  const headers = { Accept: 'application/json, application/problem+json' }
  const csrf = cookies.get('__Host-XSRF-TOKEN') ?? cookies.get('XSRF-TOKEN')
  if (csrf !== undefined && method !== 'GET') headers['X-XSRF-TOKEN'] = csrf
  if (cookies.size > 0) headers.Cookie = [...cookies].map(([name, value]) => `${name}=${value}`).join('; ')
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (organization !== undefined) headers['Organization-Id'] = organization
  const response = await fetch(url, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  for (const cookie of response.headers.getSetCookie()) {
    const [pair, ...attributes] = cookie.split(';')
    const separator = pair.indexOf('=')
    const name = pair.slice(0, separator).trim()
    const value = pair.slice(separator + 1).trim()
    if (value === '' || attributes.some((attribute) => /^\s*max-age=0\s*$/i.test(attribute))) cookies.delete(name)
    else cookies.set(name, value)
  }
  const text = await response.text()
  return {
    status: response.status,
    type: response.headers.get('content-type') ?? '',
    retryAfter: response.headers.get('retry-after') ?? undefined,
    text,
  }
}

function expect(answer, status, what) {
  if (answer.status !== status) throw new Error(`${what}: answered ${answer.status} ${answer.text.slice(0, 300)}`)
  return answer.text === '' ? undefined : JSON.parse(answer.text)
}

/** The panel's page and the script it loads, as the browser asks them: the script's path. */
async function panel() {
  const page = await call('GET', `${PANEL}/`)
  if (page.status !== 200 || !page.type.startsWith('text/html')) {
    throw new Error(`the panel's page: answered ${page.status} ${page.type}`)
  }
  const script = /<script[^>]+src="([^"]+\.js)"/.exec(page.text)?.[1]
  if (script === undefined) throw new Error("the panel's page names no script")
  const loaded = await call('GET', new URL(script, `${PANEL}/`).href)
  if (loaded.status !== 200 || !/javascript/.test(loaded.type)) {
    throw new Error(`the panel's script ${script}: answered ${loaded.status} ${loaded.type}`)
  }
  return script
}

/** A wallet of the check's own, through the panel's forwarding: a write, with the session's CSRF token. */
async function wallet(organization, reference) {
  expect(
    await call('POST', `${API}/wallets`, {
      organization,
      body: { holder: { kind: 'customer', externalReference: reference, name: 'Panel check' }, currency: 'COP' },
    }),
    201,
    `the wallet ${reference}`,
  )
}

/** Every read the API publishes without a parameter in its path, through the panel: its status, by path. */
async function reads(organization) {
  const published = JSON.parse(readFileSync('/checks/openapi.json', 'utf8'))
  const paths = Object.entries(published.paths)
    .filter(([path, operations]) => operations.get !== undefined && !path.includes('{'))
    .map(([path]) => path)
    .sort()
  if (paths.length === 0) throw new Error('the published API document has no read without a parameter')
  const statuses = {}
  for (const path of paths) {
    statuses[path] = (await call('GET', `${PANEL}${path}`, { organization })).status
  }
  return statuses
}

function counted(statuses) {
  const seen = new Map()
  for (const status of Object.values(statuses)) seen.set(status, (seen.get(status) ?? 0) + 1)
  return [...seen]
    .sort(([a], [b]) => a - b)
    .map(([status, count]) => `${count} × ${status}`)
    .join(', ')
}

if (step === 'before') {
  const script = await panel()
  expect(await call('GET', `${API}/auth/csrf`), 204, 'the CSRF token')
  const run = crypto.randomUUID()
  const person = expect(
    await call('POST', `${API}/auth/register`, {
      body: {
        email: `panel-check-${run.slice(0, 8)}@example.com`,
        displayName: 'Panel check',
        password: `${crypto.randomUUID()}${crypto.randomUUID()}`,
        organizationName: 'Panel check (synthetic)',
      },
    }),
    201,
    "the check's registration",
  )
  const organization = person.organizations[0].id
  await wallet(organization, 'panel-check-before')
  const statuses = await reads(organization)
  const failing = Object.entries(statuses).filter(([, status]) => status >= 500)
  if (failing.length > 0) {
    throw new Error(`before the change, reads answered a server error: ${failing.map((each) => each.join(' ')).join(', ')}`)
  }
  writeFileSync(STATE, JSON.stringify({ cookies: [...cookies], organization, script, statuses }))
  console.log(
    `before the change: the panel's page and its script ${script}; a person signed up, a wallet made, and the ` +
      `${Object.keys(statuses).length} published reads without a parameter answered (${counted(statuses)}), through it`,
  )
} else if (step === 'after') {
  const kept = JSON.parse(readFileSync(STATE, 'utf8'))
  const script = await panel()
  if (script !== kept.script) {
    throw new Error(`the panel serves the script ${script}, not ${kept.script} of the panel before the change`)
  }
  for (const [name, value] of kept.cookies) cookies.set(name, value)
  const statuses = await reads(kept.organization)
  const changed = Object.keys(kept.statuses)
    .filter((path) => statuses[path] !== kept.statuses[path] || statuses[path] >= 500)
    .map((path) => `${path}: ${kept.statuses[path]} before, ${statuses[path] ?? 'not asked'} now`)
  if (changed.length > 0) {
    console.log('through the panel before the change, the new API answered these reads otherwise:')
    for (const line of changed) console.log(`  ${line}`)
    process.exit(1)
  }
  await wallet(kept.organization, 'panel-check-after')
  console.log(
    `the panel of the version before (its script ${script}), with the session the API before gave, through its ` +
      `forwarding to the new API: the ${Object.keys(statuses).length} published reads without a parameter answered ` +
      `as before (${counted(statuses)}), and a write made a wallet`,
  )
} else {
  console.error('usage: node panel.mjs before|after')
  process.exit(2)
}
