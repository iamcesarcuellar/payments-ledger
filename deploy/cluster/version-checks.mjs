// The version checks' own identity (deploy/cluster/versions.sh, ADR 228), made through the API as anyone makes one: a
// person who registers with an organization of the checks' own, an API token of that organization that may only record
// journal entries, and the two accounts each check moves 1.00 COP between: the chart's bank account of payouts in COP,
// which it debits, and a wallet of the checks', which it credits. Nothing else is touched.
//
// Plain Node, no packages: versions.sh runs it in a one-off container from the pinned Node image on the cluster's
// network, over the entrance's HTTPS, as make demo ON=cluster runs the demo's script. It prints what the checks' Secret
// holds, one key=value per line, and nothing else; versions.sh puts it into the Secret without showing it. The person's
// password is random and kept nowhere: the token is all the checks use. Every name is synthetic.

const API = `${process.env.LEDGER_PANEL_URL}/api/v1`
const cookies = new Map()

/** One request with the session's cookies, its CSRF token and, when given, the organization and the key. */
async function call(method, path, { body, organization, key } = {}) {
  const headers = { Accept: 'application/json' }
  const csrf = cookies.get('__Host-XSRF-TOKEN') ?? cookies.get('XSRF-TOKEN')
  if (csrf !== undefined) headers['X-XSRF-TOKEN'] = csrf
  if (cookies.size > 0) headers.Cookie = [...cookies].map(([name, value]) => `${name}=${value}`).join('; ')
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (organization !== undefined) headers['Organization-Id'] = organization
  if (key !== undefined) headers['Idempotency-Key'] = `"${key}"`
  const response = await fetch(API + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  for (const cookie of response.headers.getSetCookie()) {
    const [pair] = cookie.split(';')
    const separator = pair.indexOf('=')
    const name = pair.slice(0, separator).trim()
    const value = pair.slice(separator + 1).trim()
    if (value === '') cookies.delete(name)
    else cookies.set(name, value)
  }
  const text = await response.text()
  return { status: response.status, body: text === '' ? undefined : JSON.parse(text) }
}

/** The answer's body, when the API answered the status expected; what it answered otherwise, named. */
function expect(answer, status, what) {
  if (answer.status !== status) {
    throw new Error(`${what}: the API answered ${answer.status} ${JSON.stringify(answer.body)}`)
  }
  return answer.body
}

const run = crypto.randomUUID()
expect(await call('GET', '/auth/csrf'), 204, 'the CSRF token')
const person = expect(
  await call('POST', '/auth/register', {
    body: {
      email: `version-checks-${run.slice(0, 8)}@example.com`,
      displayName: 'Version checks',
      password: `${crypto.randomUUID()}${crypto.randomUUID()}`,
      organizationName: 'Version checks (synthetic)',
    },
  }),
  201,
  "the checks' registration",
)
const organization = person.organizations[0].id
const token = expect(
  await call('POST', '/organization/tokens', {
    organization,
    key: `version-checks-token-${run}`,
    body: { name: 'version-checks', scopes: ['entries.record'] },
  }),
  201,
  "the checks' token",
)
const chart = expect(await call('GET', '/accounts', { organization }), 200, 'the chart of accounts')
const bank = chart.items.find((account) => account.purpose === 'payout_bank' && account.currency === 'COP')
if (bank === undefined) throw new Error('the chart has no payout_bank account in COP')
const wallet = expect(
  await call('POST', '/wallets', {
    organization,
    body: { holder: { kind: 'merchant', externalReference: 'version-checks', name: 'Version checks' }, currency: 'COP' },
  }),
  201,
  "the checks' wallet",
)
// The keys of the Secret the chart's checks read (deploy/chart/templates/versions.yaml).
console.log(`token=${token.secret}`)
console.log(`debit=${bank.id}`)
console.log(`credit=${wallet.account.id}`)
