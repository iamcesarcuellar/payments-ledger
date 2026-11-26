// Synthetic demo data with ledger rules: the demo organizations, their members, their wallets, their
// journal entries and their holds, created through the API as the demo owner so that the same rules apply
// to them as to everything else. The people come first from demo-data.sql. Every name and figure is
// fictional; the story is set in Medellín.
//
// Plain Node, no packages: make demo runs it in a one-off container from the pinned Node image, and it
// talks to the API through the panel's address, as a browser does. Safe to repeat: organizations are
// found by name, members and wallets that exist answer 409, each entry and each hold has a fixed
// idempotency key and is skipped when one with its description exists already, and a hold is captured or
// released only while it is still active.

const API = `${process.env.LEDGER_PANEL_URL ?? 'http://web:8080'}/api/v1`
const cookies = new Map()

/** One request with the session cookies, the CSRF token and, when given, the organization and the key. */
async function request(method, path, { body, organization, key } = {}) {
  const headers = { Accept: 'application/json' }
  if (cookies.has('XSRF-TOKEN')) headers['X-XSRF-TOKEN'] = cookies.get('XSRF-TOKEN')
  if (cookies.size > 0) headers.Cookie = [...cookies].map(([name, value]) => `${name}=${value}`).join('; ')
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (organization !== undefined) headers['Organization-Id'] = organization
  if (key !== undefined) headers['Idempotency-Key'] = `"${key}"`
  const response = await fetch(API + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  for (const cookie of response.headers.getSetCookie()) {
    const [pair, ...attributes] = cookie.split(';')
    const separator = pair.indexOf('=')
    const name = pair.slice(0, separator).trim()
    const value = pair.slice(separator + 1).trim()
    if (value === '' || attributes.some((attribute) => /^\s*max-age=0\s*$/i.test(attribute))) {
      cookies.delete(name)
    } else {
      cookies.set(name, value)
    }
  }
  const text = await response.text()
  return { status: response.status, body: text === '' ? undefined : JSON.parse(text) }
}

/** The body of an answer with the wanted status; a 409 of the tolerated type means the record exists already. */
function expect(answer, wanted, tolerated) {
  if (answer.status === wanted) return answer.body
  if (tolerated !== undefined && answer.status === 409 && String(answer.body?.type ?? '').endsWith(`#${tolerated}`)) {
    return answer.body
  }
  throw new Error(`the API answered ${answer.status} where ${wanted} was expected: ${JSON.stringify(answer.body)}`)
}

async function organization(name) {
  const mine = expect(await request('GET', '/organizations'), 200)
  const found = mine.items.find((candidate) => candidate.name === name)
  if (found !== undefined) return found.id
  return expect(await request('POST', '/organizations', { body: { name } }), 201).id
}

async function member(organizationId, email, role) {
  expect(await request('POST', '/organization/members', { organization: organizationId, body: { email, role } }), 201, 'already-a-member')
}

/** Creates the wallet if needed and returns the identifier of its ledger account. */
async function wallet(organizationId, kind, externalReference, name) {
  const body = { holder: { kind, externalReference, name }, currency: 'COP' }
  const answer = await request('POST', '/wallets', { organization: organizationId, body })
  if (answer.status === 201) return answer.body.account.id
  const existing = expect(answer, 201, 'wallet-already-exists')
  return expect(await request('GET', `/wallets/${existing.walletId}`, { organization: organizationId }), 200).account.id
}

/** The system posting account of that purpose in COP. */
async function systemAccount(organizationId, purpose) {
  const chart = expect(await request('GET', '/accounts', { organization: organizationId }), 200)
  const found = chart.items.find((account) => account.purpose === purpose && account.currency === 'COP')
  if (found === undefined) throw new Error(`the chart has no ${purpose} account in COP`)
  return found.id
}

async function entriesByDescription(organizationId) {
  const page = expect(await request('GET', '/entries?limit=200', { organization: organizationId }), 200)
  return new Map(page.items.map((entry) => [entry.description, entry]))
}

/** Pesos to centavos, the minor unit the API counts in. */
const cop = (pesos) => pesos * 100

/** A two-line entry: debit one account, credit another, the same amount in COP. */
async function entry(organizationId, existing, key, description, debitAccount, creditAccount, pesos) {
  if (existing.has(description)) return
  const lines = [
    { accountId: debitAccount, side: 'debit', amount: cop(pesos), currency: 'COP' },
    { accountId: creditAccount, side: 'credit', amount: cop(pesos), currency: 'COP' },
  ]
  const recorded = expect(await request('POST', '/entries', { organization: organizationId, key, body: { description, lines } }), 201)
  existing.set(description, recorded)
}

async function holdsByDescription(organizationId) {
  const page = expect(await request('GET', '/holds?limit=200', { organization: organizationId }), 200)
  return new Map(page.items.map((hold) => [hold.description, hold]))
}

/** A hold in COP on an account, placed once; expiresIn is in seconds, and the API's default when absent. */
async function hold(organizationId, existing, key, description, accountId, pesos, expiresIn) {
  const found = existing.get(description)
  if (found !== undefined) return found
  const body = { accountId, amount: cop(pesos), currency: 'COP', description }
  if (expiresIn !== undefined) body.expiresIn = expiresIn
  const placed = expect(await request('POST', '/holds', { organization: organizationId, key, body }), 201)
  existing.set(description, placed)
  return placed
}

/** Captures part of an active hold into one account; the rest of the hold becomes available again. */
async function capture(organizationId, held, key, pesos, destination) {
  if (held.status !== 'active') return
  const body = { amount: cop(pesos), destinations: [{ accountId: destination, amount: cop(pesos) }] }
  expect(await request('POST', `/holds/${held.id}/capture`, { organization: organizationId, key, body }), 200)
}

async function release(organizationId, held) {
  if (held.status !== 'active') return
  expect(await request('POST', `/holds/${held.id}/release`, { organization: organizationId }), 200)
}

async function reversal(organizationId, existing, key, originalDescription, description) {
  const original = existing.get(originalDescription)
  if (original === undefined || original.reversedBy !== null || existing.has(description)) return
  expect(
    await request('POST', `/entries/${original.id}/reverse`, { organization: organizationId, key, body: { description } }),
    201,
    'entry-already-reversed',
  )
}

async function main() {
  expect(await request('GET', '/auth/csrf'), 204)
  expect(await request('POST', '/auth/login', { body: { email: 'demo@example.com', password: 'password' } }), 200)

  const walletCompany = await organization('Demo Wallet SAS')
  const marketplace = await organization('Demo Marketplace SAS')

  await member(walletCompany, 'admin@example.com', 'admin')
  await member(walletCompany, 'operator@example.com', 'operator')
  await member(walletCompany, 'viewer@example.com', 'viewer')

  const camila = await wallet(walletCompany, 'customer', 'CUS-0001', 'Camila Ospina')
  const andres = await wallet(walletCompany, 'customer', 'CUS-0002', 'Andrés Vélez')
  const laura = await wallet(walletCompany, 'customer', 'CUS-0003', 'Laura Mejía')
  const julian = await wallet(walletCompany, 'customer', 'CUS-0004', 'Julián Cardona')
  const bakery = await wallet(walletCompany, 'merchant', 'MER-0001', 'Panadería Demo Laureles')
  const hardware = await wallet(walletCompany, 'merchant', 'MER-0002', 'Ferretería Demo Belén')

  const flowers = await wallet(marketplace, 'merchant', 'MER-0001', 'Flores Demo Santa Elena')
  const cafe = await wallet(marketplace, 'merchant', 'MER-0002', 'Café Demo Manila')

  // Demo Wallet SAS: capital in the bank, four top-ups through the rail, three purchases, one of them returned.
  {
    const existing = await entriesByDescription(walletCompany)
    const bank = await systemAccount(walletCompany, 'payout_bank')
    const capital = await systemAccount(walletCompany, 'capital')
    const rail = await systemAccount(walletCompany, 'rail_clearing')
    await entry(walletCompany, existing, 'demo-capital-contribution', 'Capital contribution from the shareholders', bank, capital, 80_000_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0001', 'Top-up through the instant-payment rail for CUS-0001', rail, camila, 450_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0002', 'Top-up through the instant-payment rail for CUS-0002', rail, andres, 1_200_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0003', 'Top-up through the instant-payment rail for CUS-0003', rail, laura, 300_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0004', 'Top-up through the instant-payment rail for CUS-0004', rail, julian, 750_000)
    await entry(walletCompany, existing, 'demo-purchase-CUS-0001-MER-0001', 'Purchase by CUS-0001 at Panadería Demo Laureles', camila, bakery, 18_500)
    await entry(walletCompany, existing, 'demo-purchase-CUS-0002-MER-0002', 'Purchase by CUS-0002 at Ferretería Demo Belén', andres, hardware, 186_900)
    await entry(walletCompany, existing, 'demo-purchase-CUS-0004-MER-0001', 'Purchase by CUS-0004 at Panadería Demo Laureles', julian, bakery, 42_300)
    await reversal(walletCompany, existing, 'demo-return-CUS-0002-MER-0002', 'Purchase by CUS-0002 at Ferretería Demo Belén',
      'Purchase returned at Ferretería Demo Belén')

    // Holds: an order waiting at the hardware store for as long as a hold may last (30 days), a cake paid
    // in two phases (held at the estimate, captured at the final price, the rest back to the customer),
    // and a bicycle deposit released when the bicycle came back.
    const holds = await holdsByDescription(walletCompany)
    await hold(walletCompany, holds, 'demo-hold-CUS-0003-MER-0002', 'Order of tools reserved at Ferretería Demo Belén for CUS-0003',
      laura, 95_000, 2_592_000)
    const cake = await hold(walletCompany, holds, 'demo-hold-CUS-0001-MER-0001',
      'Birthday cake ordered by CUS-0001 at Panadería Demo Laureles', camila, 85_000)
    await capture(walletCompany, cake, 'demo-capture-CUS-0001-MER-0001', 72_400, bakery)
    const deposit = await hold(walletCompany, holds, 'demo-hold-CUS-0004-deposit', 'Bicycle rental deposit for CUS-0004 in Laureles',
      julian, 60_000, 86_400)
    await release(walletCompany, deposit)
  }

  // Demo Marketplace SAS: capital in the bank and the sales its two merchants collected through the rail.
  {
    const existing = await entriesByDescription(marketplace)
    const bank = await systemAccount(marketplace, 'payout_bank')
    const capital = await systemAccount(marketplace, 'capital')
    const rail = await systemAccount(marketplace, 'rail_clearing')
    await entry(marketplace, existing, 'demo-capital-contribution', 'Capital contribution from the shareholders', bank, capital, 25_000_000)
    await entry(marketplace, existing, 'demo-sales-MER-0001', 'Sales collected through the instant-payment rail for MER-0001', rail, flowers, 2_350_000)
    await entry(marketplace, existing, 'demo-sales-MER-0002', 'Sales collected through the instant-payment rail for MER-0002', rail, cafe, 1_180_000)
  }

  expect(await request('POST', '/auth/logout'), 204)
}

try {
  await main()
  console.log('Demo data loaded.')
} catch (failure) {
  console.error(`Demo data: ${failure.message}`)
  process.exitCode = 1
}
