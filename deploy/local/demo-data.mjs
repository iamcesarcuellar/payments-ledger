// Synthetic demo data with ledger rules: the demo organizations, their members, their wallets, their
// journal entries, their holds, their payment keys, their prices, the payments of the simulated instant-payment
// rail and a refund, payouts through the simulated bank, and three days of reconciliation against the rail's
// settlement files, created through the API as the demo owner and its members (and through the simulator's own API)
// so that the same rules apply to them as to everything else. The people come first from
// demo-data.sql. Every name, document, address, phone number, email address, bank account and figure is fictional;
// the destination banks are the simulator's fictitious ones; the story is set in Medellín. The rates are examples.
//
// Plain Node, no packages: make demo runs it in a one-off container from the pinned Node image, and it
// talks to the API and to the simulator through the panel's address, as a browser does. Safe to repeat:
// organizations are found by name, an invitation of someone already a member or already invited answers 409 (each
// becomes a membership when its person signs in), wallets that exist answer 409, each entry and each hold has a
// fixed idempotency key and is skipped when one with its description exists already, a hold is captured or
// released only while it is still active, documents and keys are given only when missing, a price gets a new
// version only when the one in force differs, each rail payment has a fixed end-to-end identifier and is found by
// it before it is sent, a payment is returned only while it is completed and refunded only while it has
// no refund, each deposit at the bank has a fixed reference, destinations and payouts are found before they are
// asked for, the bank's day is closed only while a demo payout waits for it, the webhook destination is found by
// its address before it is created (its secret goes to the simulator's test receiver only when the receiver lacks one),
// the rail's day is closed only while the marketplace's settlement files show that day has not been, each
// proposal and decision of an adjustment is made only once, the marketplace's read-only API token is created only when
// it has none of that name that still works (its secret is neither kept nor printed), and sealing makes a seal only of
// entries that wait for one.
//
// LEDGER_DEMO_LANGUAGE=es writes the demo's own words in Spanish, for a panel shown in Spanish, as its pictures in Spanish
// are (ADR 284): the organizations, the descriptions, the notes and the payers. The names of people, places and codes are
// the same in both. Organizations and descriptions are how a repetition finds what is there: the demo in one language
// does not find what the other made, so each goes on a stack of its own.

const SPANISH = process.env.LEDGER_DEMO_LANGUAGE === 'es'
/** The demo's words in the language it writes. */
const say = (english, spanish) => (SPANISH ? spanish : english)
/** A synthetic payer, said so in the language of the demo: in Spanish, as a man or as a woman. */
const payer = (name, woman) => `${name} (${say('synthetic payer', woman ? 'pagadora sintética' : 'pagador sintético')})`

// The organizations' names are names, the same in both languages: the panel lists them in the same order in each.
const MARKETPLACE = 'Demo Marketplace SAS'
const CAPITAL = say('Capital contribution from the shareholders', 'Aporte de capital de los accionistas')

const API = `${process.env.LEDGER_PANEL_URL ?? 'http://web:8080'}/api/v1`
const cookies = new Map()

/**
 * One request with a session's cookies, the CSRF token and, when given, the organization and the key. A request over
 * the API's limit (429) was not handled: it is sent again once the wait its Retry-After names has passed.
 */
async function send(jar, method, path, { body, organization, key } = {}) {
  for (let attempt = 1; ; attempt++) {
    const answer = await sendOnce(jar, method, path, { body, organization, key })
    if (answer.status !== 429 || attempt === 10) return answer
    await new Promise((resolve) => setTimeout(resolve, Math.max(1, Number(answer.retryAfter ?? '1')) * 1000))
  }
}

async function sendOnce(jar, method, path, { body, organization, key }) {
  const headers = { Accept: 'application/json' }
  const csrf = jar.get('__Host-XSRF-TOKEN') ?? jar.get('XSRF-TOKEN')
  if (csrf !== undefined) headers['X-XSRF-TOKEN'] = csrf
  if (jar.size > 0) headers.Cookie = [...jar].map(([name, value]) => `${name}=${value}`).join('; ')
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
      jar.delete(name)
    } else {
      jar.set(name, value)
    }
  }
  const text = await response.text()
  return {
    status: response.status,
    body: text === '' ? undefined : JSON.parse(text),
    retryAfter: response.headers.get('retry-after') ?? undefined,
  }
}

/** A request as the demo owner. */
async function request(method, path, options = {}) {
  return send(cookies, method, path, options)
}

/** Another demo member's session, with cookies of its own, signed in once. */
async function memberSession(email) {
  const jar = new Map()
  const call = (method, path, options = {}) => send(jar, method, path, options)
  expect(await call('GET', '/auth/csrf'), 204)
  expect(await call('POST', '/auth/login', { body: { email, password: 'password' } }), 200)
  return call
}

/**
 * The body of an answer with the wanted status; a 409 of the tolerated type means the record exists already. Any other
 * answer stops the load, saying its status and, for a problem, its type and detail: never a record, which may name
 * people.
 */
function expect(answer, wanted, tolerated) {
  if (answer.status === wanted) return answer.body
  if (tolerated !== undefined && answer.status === 409 && String(answer.body?.type ?? '').endsWith(`#${tolerated}`)) {
    return answer.body
  }
  const problem = typeof answer.body?.type === 'string' ? `: ${answer.body.type} ${answer.body.detail ?? ''}` : ''
  throw new Error(`the API answered ${answer.status} where ${wanted} was expected${problem}`)
}

async function organization(name) {
  const mine = expect(await request('GET', '/organizations'), 200)
  const found = mine.items.find((candidate) => candidate.name === name)
  if (found !== undefined) return found.id
  return expect(await request('POST', '/organizations', { body: { name } }), 201).id
}

/** Invites a demo person with a role; the invitation becomes a membership when they sign in. */
async function member(organizationId, email, role) {
  const answer = await request('POST', '/organization/invitations', { organization: organizationId, body: { email, role } })
  if (answer.status === 409 && String(answer.body?.type ?? '').endsWith('#already-invited')) return
  expect(answer, 201, 'already-a-member')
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

const SIMULATOR = `${process.env.LEDGER_PANEL_URL ?? 'http://web:8080'}/simulator/api/v1`

/** A request to the simulated rail's own API, through the panel's address; it takes no session. */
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

const pause = (millis) => new Promise((resolve) => setTimeout(resolve, millis))

/** The wallet itself (created if needed), with its holder and its status. */
async function walletRecord(organizationId, kind, externalReference, name) {
  const body = { holder: { kind, externalReference, name }, currency: 'COP' }
  const answer = await request('POST', '/wallets', { organization: organizationId, body })
  if (answer.status === 201) return answer.body
  const existing = expect(answer, 201, 'wallet-already-exists')
  return expect(await request('GET', `/wallets/${existing.walletId}`, { organization: organizationId }), 200)
}

/** Gives the holder its document once; the same document again changes nothing. */
async function holderDocument(organizationId, wallet, type, number) {
  if (wallet.holder.document !== null) return
  expect(await request('PUT', `/wallets/${wallet.id}/holder/document`, { organization: organizationId, body: { type, number } }), 200)
}

/**
 * The wallet's active key of that kind, registered once (with the value given, when the kind takes one). A wallet that
 * already has a key of that kind keeps it, whatever its value: payments are sent to the value the key has.
 */
async function paymentKey(organizationId, wallet, type, value) {
  const keys = expect(await request('GET', `/wallets/${wallet.id}/payment-keys`, { organization: organizationId }), 200)
  const found = keys.items.find((key) => key.status === 'active' && key.type === type)
  if (found !== undefined) return found
  const body = value === undefined ? { type } : { type, value }
  return expect(await request('POST', `/wallets/${wallet.id}/payment-keys`, { organization: organizationId,
    key: `demo-key-${wallet.holder.externalReference}-${type}`, body }), 201)
}

/**
 * Sends a payment from the rail's external participant, once per end-to-end identifier, waits until the rail
 * and the ledger are done with it, and returns the ledger's payment. A payment the ledger already has under that
 * identifier is returned as it is, and nothing is sent again: a wallet loaded before the examples moved to their
 * ranges keeps its older key (ADR 151), which the API now shows masked when it is a document (ADR 180), so its order
 * could not be sent again as it was.
 */
async function railPayment(organizationId, endToEndId, order) {
  const loaded = expect(await request('GET', '/payments?limit=200', { organization: organizationId }), 200).items
    .find((item) => item.endToEndId === endToEndId && item.status !== 'accepted')
  if (loaded !== undefined) return loaded
  let transfer = await simulator('POST', '/transfers', { ...order, endToEndId })
  for (let attempt = 0; transfer.status === 'pending' && attempt < 60; attempt++) {
    await pause(500)
    transfer = await simulator('GET', `/transfers/${transfer.id}`)
  }
  for (let attempt = 0; attempt < 60; attempt++) {
    const page = expect(await request('GET', '/payments?limit=200', { organization: organizationId }), 200)
    const payment = page.items.find((item) => item.railTransactionId === transfer.id)
    if (payment !== undefined && payment.status !== 'accepted') return payment
    if (payment === undefined && transfer.status === 'rejected' && transfer.creditorAnswer === null) {
      throw new Error(`the rail rejected ${endToEndId} on its own: ${transfer.reason}`)
    }
    await pause(500)
  }
  throw new Error(`the payment ${endToEndId} did not end in time`)
}

async function main() {
  expect(await request('GET', '/auth/csrf'), 204)
  expect(await request('POST', '/auth/login', { body: { email: 'demo@example.com', password: 'password' } }), 200)

  const walletCompany = await organization('Demo Wallet SAS')
  const marketplace = await organization(MARKETPLACE)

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
    const topUp = (reference) => say(`Top-up through the instant-payment rail for ${reference}`, `Recarga por el riel de pagos inmediatos para ${reference}`)
    const purchase = (reference, merchant) => say(`Purchase by ${reference} at ${merchant}`, `Compra de ${reference} en ${merchant}`)
    await entry(walletCompany, existing, 'demo-capital-contribution', CAPITAL, bank, capital, 80_000_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0001', topUp('CUS-0001'), rail, camila, 450_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0002', topUp('CUS-0002'), rail, andres, 1_200_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0003', topUp('CUS-0003'), rail, laura, 300_000)
    await entry(walletCompany, existing, 'demo-top-up-CUS-0004', topUp('CUS-0004'), rail, julian, 750_000)
    await entry(walletCompany, existing, 'demo-purchase-CUS-0001-MER-0001', purchase('CUS-0001', 'Panadería Demo Laureles'), camila, bakery, 18_500)
    await entry(walletCompany, existing, 'demo-purchase-CUS-0002-MER-0002', purchase('CUS-0002', 'Ferretería Demo Belén'), andres, hardware, 186_900)
    await entry(walletCompany, existing, 'demo-purchase-CUS-0004-MER-0001', purchase('CUS-0004', 'Panadería Demo Laureles'), julian, bakery, 42_300)
    await reversal(walletCompany, existing, 'demo-return-CUS-0002-MER-0002', purchase('CUS-0002', 'Ferretería Demo Belén'),
      say('Purchase returned at Ferretería Demo Belén', 'Compra devuelta en Ferretería Demo Belén'))

    // Holds: an order waiting at the hardware store for as long as a hold may last (30 days), a cake paid
    // in two phases (held at the estimate, captured at the final price, the rest back to the customer),
    // and a bicycle deposit released when the bicycle came back.
    const holds = await holdsByDescription(walletCompany)
    await hold(walletCompany, holds, 'demo-hold-CUS-0003-MER-0002',
      say('Order of tools reserved at Ferretería Demo Belén for CUS-0003', 'Pedido de herramientas reservado en Ferretería Demo Belén para CUS-0003'),
      laura, 95_000, 2_592_000)
    const cake = await hold(walletCompany, holds, 'demo-hold-CUS-0001-MER-0001',
      say('Birthday cake ordered by CUS-0001 at Panadería Demo Laureles', 'Torta de cumpleaños encargada por CUS-0001 en Panadería Demo Laureles'),
      camila, 85_000)
    await capture(walletCompany, cake, 'demo-capture-CUS-0001-MER-0001', 72_400, bakery)
    const deposit = await hold(walletCompany, holds, 'demo-hold-CUS-0004-deposit',
      say('Bicycle rental deposit for CUS-0004 in Laureles', 'Depósito de garantía por el alquiler de una bicicleta para CUS-0004 en Laureles'),
      julian, 60_000, 86_400)
    await release(walletCompany, deposit)
  }

  // Demo Wallet SAS on the simulated instant-payment rail: each holder's document, one key of each kind spread
  // over the wallets, and five payments from the rail's simulated external participant: three completed (to a
  // key, to a static QR code and to a dynamic one), one rejected (to a wallet closed after its key was given)
  // and one returned. Fixed end-to-end identifiers and idempotency keys make every step safe to repeat.
  {
    await simulator('GET', '/faults').then((faults) =>
      Promise.all(faults.items.filter((fault) => fault.mode !== 'off').map((fault) =>
        simulator('PUT', `/faults/${fault.kind}`, { mode: 'off' }))))
    const camilaWallet = await walletRecord(walletCompany, 'customer', 'CUS-0001', 'Camila Ospina')
    const andresWallet = await walletRecord(walletCompany, 'customer', 'CUS-0002', 'Andrés Vélez')
    const lauraWallet = await walletRecord(walletCompany, 'customer', 'CUS-0003', 'Laura Mejía')
    const julianWallet = await walletRecord(walletCompany, 'customer', 'CUS-0004', 'Julián Cardona')
    const bakeryWallet = await walletRecord(walletCompany, 'merchant', 'MER-0001', 'Panadería Demo Laureles')
    const hardwareWallet = await walletRecord(walletCompany, 'merchant', 'MER-0002', 'Ferretería Demo Belén')
    const formerWallet = await walletRecord(walletCompany, 'customer', 'CUS-0005', 'Sebastián Gil')
    // The API shows a document masked: the payer types it whole, so the loader keeps its own copy. A wallet loaded
    // before the examples moved to their ranges keeps its older document; its payment was sent then, and is found.
    const camilaDocument = '9990000001'
    await holderDocument(walletCompany, camilaWallet, 'cc', camilaDocument)
    await holderDocument(walletCompany, andresWallet, 'cc', '9990000002')
    await holderDocument(walletCompany, lauraWallet, 'cc', '9990000003')
    await holderDocument(walletCompany, julianWallet, 'pp', 'DEMO00004')
    await holderDocument(walletCompany, formerWallet, 'cc', '9990000005')
    await holderDocument(walletCompany, bakeryWallet, 'nit', '123456789-6')
    await holderDocument(walletCompany, hardwareWallet, 'nit', '987654321-7')

    await paymentKey(walletCompany, camilaWallet, 'document')
    const andresKey = await paymentKey(walletCompany, andresWallet, 'mobile', '3995550102')
    await paymentKey(walletCompany, lauraWallet, 'email', 'laura.mejia@example.com')
    const hardwareKey = await paymentKey(walletCompany, hardwareWallet, 'alphanumeric')
    const bakeryKey = await paymentKey(walletCompany, bakeryWallet, 'merchant_code')
    const formerKey = await paymentKey(walletCompany, formerWallet, 'email', 'sebastian.gil@example.com')
    if (formerWallet.status === 'active') {
      expect(await request('POST', `/wallets/${formerWallet.id}/close`, { organization: walletCompany }), 200)
    }

    const staticCode = expect(await request('GET', `/wallets/${bakeryWallet.id}/payment-keys/${bakeryKey.id}/qr-code`,
      { organization: walletCompany }), 200)
    const dynamicCode = expect(await request('GET',
      `/wallets/${hardwareWallet.id}/payment-keys/${hardwareKey.id}/qr-code?amount=${cop(186_900)}&reference=FACT-1047`,
      { organization: walletCompany }), 200)
    await railPayment(walletCompany, 'DEMOPAY0001', { key: { type: 'mobile', value: andresKey.value }, amount: cop(230_000),
      payerName: payer('Mariana Londoño', true) })
    await railPayment(walletCompany, 'DEMOPAY0002', { qr: staticCode.content, amount: cop(18_500),
      payerName: payer('Tomás Quintero', false) })
    await railPayment(walletCompany, 'DEMOPAY0003', { qr: dynamicCode.content, payerName: payer('Isabela Duque', true) })
    await railPayment(walletCompany, 'DEMOPAY0004', { key: { type: 'email', value: formerKey.value }, amount: cop(50_000),
      payerName: payer('Samuel Betancur', false) })
    const toReturn = await railPayment(walletCompany, 'DEMOPAY0005', { key: { type: 'document', value: camilaDocument },
      amount: cop(95_000), payerName: payer('Valeria Gaviria', true) })
    if (toReturn.status === 'completed') {
      expect(await request('POST', `/payments/${toReturn.id}/return`, { organization: walletCompany,
        key: 'demo-return-DEMOPAY0005', body: { reason: 'duplicate_payment' } }), 200)
    }
  }

  // Demo Marketplace SAS: capital in the bank and the sales its two merchants collected through the rail.
  {
    const existing = await entriesByDescription(marketplace)
    const bank = await systemAccount(marketplace, 'payout_bank')
    const capital = await systemAccount(marketplace, 'capital')
    const rail = await systemAccount(marketplace, 'rail_clearing')
    const sales = (reference) => say(`Sales collected through the instant-payment rail for ${reference}`, `Ventas recaudadas por el riel de pagos inmediatos para ${reference}`)
    await entry(marketplace, existing, 'demo-capital-contribution', CAPITAL, bank, capital, 25_000_000)
    await entry(marketplace, existing, 'demo-sales-MER-0001', sales('MER-0001'), rail, flowers, 2_350_000)
    await entry(marketplace, existing, 'demo-sales-MER-0002', sales('MER-0002'), rail, cafe, 1_180_000)
  }

  // Demo Marketplace SAS charges its merchants: its fictional details as withholding agent, an example fee of 1.20 %
  // plus COP 300 per payment, VAT of 19 % on the fee, the example withholding rule (income tax, 1.5 %) and a release
  // delay of one day. Flores Demo Santa Elena pays what the organization sets; Café Demo Manila has both exceptions:
  // a fee of 0.90 % with no fixed part and a delay of seven days. Rates are integers in thousandths of a percent.
  // Each price is written only when what is in force differs, so repeating make demo adds no version. Demo Wallet
  // SAS charges nothing. Then both merchants get their document and keys, and six payments arrive through the rail,
  // one of them returned.
  {
    await member(marketplace, 'admin@example.com', 'admin')
    await member(marketplace, 'operator@example.com', 'operator')
    await member(marketplace, 'viewer@example.com', 'viewer')

    const prices = expect(await request('GET', '/pricing', { organization: marketplace }), 200)
    const agent = { legalName: MARKETPLACE, nit: '999000111-4',
      address: `Calle 10 # 00-00, oficina 101 (${say('synthetic address', 'dirección sintética')})`, city: 'Medellín' }
    const currentAgent = prices.agent.current
    if (currentAgent === null || Object.keys(agent).some((field) => currentAgent[field] !== agent[field])) {
      expect(await request('POST', '/pricing/agent', { organization: marketplace, body: agent }), 201)
    }
    const fee = { rate: 1200, fixedAmount: cop(300), minimumAmount: null, maximumAmount: null }
    if (!sameFee(prices.fee.current, fee)) {
      expect(await request('POST', '/pricing/fee', { organization: marketplace, body: fee }), 201)
    }
    if (prices.vat.current?.rate !== 19000) {
      expect(await request('POST', '/pricing/vat', { organization: marketplace, body: { rate: 19000 } }), 201)
    }
    const ruleName = say('Income tax withholding (example rate)', 'Retención en la fuente por renta (porcentaje de ejemplo)')
    const rule = prices.withholdings.rules.find((candidate) => candidate.tax === 'income'
      && candidate.versions.some((version) => version.name === ruleName))
    if (rule === undefined) {
      expect(await request('POST', '/pricing/withholdings', { organization: marketplace,
        body: { tax: 'income', name: ruleName, rate: 1500, enabled: true } }), 201)
    } else if (rule.current.name !== ruleName || rule.current.rate !== 1500 || !rule.current.enabled) {
      expect(await request('POST', `/pricing/withholdings/${rule.id}/versions`, { organization: marketplace,
        body: { name: ruleName, rate: 1500, enabled: true } }), 201)
    }
    if (prices.release.current?.delaySeconds !== 86_400) {
      expect(await request('POST', '/pricing/release', { organization: marketplace,
        body: { delaySeconds: 86_400 } }), 201)
    }

    const flowersWallet = await walletRecord(marketplace, 'merchant', 'MER-0001', 'Flores Demo Santa Elena')
    const cafeWallet = await walletRecord(marketplace, 'merchant', 'MER-0002', 'Café Demo Manila')
    const cafePricing = expect(await request('GET', `/wallets/${cafeWallet.id}/pricing`, { organization: marketplace }), 200)
    const cafeFee = { rate: 900, fixedAmount: 0, minimumAmount: null, maximumAmount: null }
    if (!sameFee(cafePricing.fee.exception.current, cafeFee)) {
      expect(await request('POST', `/wallets/${cafeWallet.id}/pricing/fee`, { organization: marketplace,
        body: cafeFee }), 201)
    }
    const cafeRelease = cafePricing.release.exception.current
    if (cafeRelease === null || !cafeRelease.enabled || cafeRelease.delaySeconds !== 604_800) {
      expect(await request('POST', `/wallets/${cafeWallet.id}/pricing/release`, { organization: marketplace,
        body: { delaySeconds: 604_800 } }), 201)
    }

    // Before its payments: the marketplace's back office in Medellín hears of every payment and payout through a webhook,
    // here the simulator's test receiver, which checks each signature with the destination's secret.
    await webhookDestination(marketplace, 'demo-marketplace',
      say('Back office of the marketplace in Medellín (the simulator\'s test receiver)', 'Área de operaciones del marketplace en Medellín (el receptor de prueba del simulador)'))

    await holderDocument(marketplace, flowersWallet, 'nit', '999000222-3')
    await holderDocument(marketplace, cafeWallet, 'nit', '999000333-2')
    const flowersKey = await paymentKey(marketplace, flowersWallet, 'mobile', '3995550201')
    const cafeKey = await paymentKey(marketplace, cafeWallet, 'mobile', '3995550202')
    await paymentKey(marketplace, flowersWallet, 'merchant_code')
    await paymentKey(marketplace, cafeWallet, 'merchant_code')

    const toFlowers = (pesos, payerName) => ({ key: { type: 'mobile', value: flowersKey.value }, amount: cop(pesos), payerName })
    const toCafe = (pesos, payerName) => ({ key: { type: 'mobile', value: cafeKey.value }, amount: cop(pesos), payerName })
    await railPayment(marketplace, 'DEMOMKT0001', toFlowers(85_000, payer('Juliana Restrepo', true)))
    await railPayment(marketplace, 'DEMOMKT0002', toFlowers(142_500, payer('Felipe Montoya', false)))
    const returned = await railPayment(marketplace, 'DEMOMKT0003', toFlowers(36_900, payer('Manuela Vásquez', true)))
    await railPayment(marketplace, 'DEMOMKT0004', toCafe(12_500, payer('Alejandro Correa', false)))
    await railPayment(marketplace, 'DEMOMKT0005', toCafe(48_000, payer('Sara Echeverri', true)))
    await railPayment(marketplace, 'DEMOMKT0006', toCafe(9_800, payer('Martín Uribe', false)))
    if (returned.status === 'completed') {
      expect(await request('POST', `/payments/${returned.id}/return`, { organization: marketplace,
        key: 'demo-return-DEMOMKT0003', body: { reason: 'requested_by_holder' } }), 200)
    }
  }

  await payoutsAndRefunds(walletCompany, marketplace)

  await reconciliation(walletCompany, marketplace)

  await backofficeToken(marketplace)

  // The worker seals what waits every few seconds; the demo seals at once, so that every demo entry is in a seal.
  await sealNow(walletCompany)
  await sealNow(marketplace)

  // The invariants of both demo organizations are evaluated now: every rule must hold. Nothing is made up to make one pass.
  await invariantsHold(walletCompany)
  await invariantsHold(marketplace)

  expect(await request('POST', '/auth/logout'), 204)
}

/**
 * Evaluates the organization's invariants (ADR 115) until every rule holds. A rule that cannot be evaluated yet (the
 * movements projection still catching up with the demo's last entries) is evaluated again a moment later; a rule that
 * fails ends the loader with its numbers.
 */
async function invariantsHold(organizationId) {
  for (let attempt = 0; attempt < 60; attempt++) {
    const answer = await request('POST', '/invariants/evaluations', { organization: organizationId })
    if (answer.status !== 200 && answer.status !== 202) {
      expect(answer, 200)
    }
    const failing = answer.body.rules.filter((rule) => rule.status === 'fails')
    if (failing.length > 0) {
      throw new Error(`an invariant fails: ${failing.map((rule) => `${rule.invariant} ${JSON.stringify(rule.figures)}`).join('; ')}`)
    }
    if (answer.status === 200 && answer.body.rules.every((rule) => rule.status === 'holds')) return
    await pause(1000)
  }
  throw new Error('the invariants did not all hold in time')
}

/**
 * Demo Marketplace SAS's read-only API token for its back office: payments, payouts and reports. It is created only when
 * the organization has no token of that name that still works; its secret, in the answer that creates it, is neither kept
 * nor printed (a person who needs it revokes this one and creates another in the panel).
 */
async function backofficeToken(organizationId) {
  const tokens = expect(await request('GET', '/organization/tokens', { organization: organizationId }), 200)
  if (tokens.items.some((token) => token.name === 'demo-backoffice' && token.status !== 'revoked')) return
  expect(await request('POST', '/organization/tokens', { organization: organizationId, key: 'demo-token-backoffice',
    body: { name: 'demo-backoffice', scopes: ['payments.view', 'payouts.view', 'reports.view'] } }), 201)
}

/** Seals what waits for a seal in the organization; with nothing new, no seal is made. */
async function sealNow(organizationId) {
  expect(await request('POST', '/seals', { organization: organizationId }), 200)
}

/**
 * Before the rail's first settlement file, the entries that were recorded by hand on the rail's clearing account (1100)
 * of the two demo organizations, when no rail was connected yet, are put right: each top-up and each sale came in by bank
 * transfer, so it is recorded again on the payout bank (1200, with the same deposit at the simulated bank, so that 1200
 * still equals that account) and the entry on 1100 is reversed. An entry and its reversal explain each other, so the
 * first file reconciles with no difference. Each step is found before it is done again.
 */
async function correctRailEntries(organizationId, corrections) {
  const existing = await entriesByDescription(organizationId)
  const bank = await systemAccount(organizationId, 'payout_bank')
  const participants = await simulator('GET', '/participants')
  const participantId = participants.items.find((item) => item.reference === organizationId)?.id
  for (const { reference, kind, name, pesos, original, replacement, correction } of corrections) {
    if (!existing.has(original)) continue
    const account = await wallet(organizationId, kind, reference, name)
    await entry(organizationId, existing, `demo-bank-transfer-${reference}`, replacement, bank, account, pesos)
    await bankDeposit(participantId, cop(pesos), `DEMO-BANK-TRANSFER-${reference}`)
    await reversal(organizationId, existing, `demo-correction-${reference}`, original, correction)
  }
}

/** The simulated rail's settlement files of a participant, newest first. */
async function railFiles(participantId) {
  return (await simulator('GET', `/settlement/files?limit=50&participantId=${encodeURIComponent(participantId)}`)).items
}

/** Reads the organization's mailbox at the rail and waits until its file of that number is reconciled by the worker. */
async function reconciled(organizationId, sequence) {
  expect(await request('POST', '/reconciliation/mailbox/read', { organization: organizationId }), 200)
  return waitFor(`file ${sequence} of the demo reconciled`, async () => {
    const files = expect(await request('GET', '/reconciliation/settlement-files?limit=50', { organization: organizationId }), 200).items
    const file = files.find((item) => item.sequence === sequence)
    if (file === undefined) {
      expect(await request('POST', '/reconciliation/mailbox/read', { organization: organizationId }), 200)
      return undefined
    }
    return file.status === 'reconciled' ? file : undefined
  })
}

/** The differences found in a file, oldest first. */
async function differencesOf(organizationId, fileId) {
  const page = expect(await request('GET', `/reconciliation/differences?fileId=${fileId}&limit=200`, { organization: organizationId }), 200)
  return page.items.reverse()
}

/**
 * Reconciliation against the simulated rail's settlement files, three days of it, all on the rail's own day closes:
 *
 * 1. the manual entries on 1100 are put right (see correctRailEntries), and the first day is closed: each organization's
 *    first file brings everything it had settled, and reconciles with no difference;
 * 2. six more payments reach Demo Marketplace SAS, and the simulator is asked for one difference of each kind in its next
 *    file: the second day's file has a line missing (missing in the rail), one late (missing in the rail until the next
 *    file), one with another amount, one twice and one the organization never received (missing in the ledger). The
 *    operator proposes the adjustment of the amount mismatch and the admin approves it; the operator proposes that of the
 *    duplicate, which waits for its approval; the rest stay open;
 * 3. the third day's file brings the late line, and its difference closes on its own.
 *
 * Each day is closed only while the marketplace's files at the rail show it has not been, so repeating make demo closes
 * no other day; payments have fixed end-to-end identifiers and each proposal and decision is made only once.
 */
async function reconciliation(walletCompany, marketplace) {
  await correctRailEntries(walletCompany, [
    ['CUS-0001', 'Camila Ospina', 450_000],
    ['CUS-0002', 'Andrés Vélez', 1_200_000],
    ['CUS-0003', 'Laura Mejía', 300_000],
    ['CUS-0004', 'Julián Cardona', 750_000],
  ].map(([reference, name, pesos]) => ({
    reference, kind: 'customer', name, pesos,
    original: say(`Top-up through the instant-payment rail for ${reference}`, `Recarga por el riel de pagos inmediatos para ${reference}`),
    replacement: say(`Top-up by bank transfer for ${reference}`, `Recarga por transferencia bancaria para ${reference}`),
    correction: say(`Top-up for ${reference} recorded on the rail's clearing account by mistake`,
      `Recarga de ${reference} registrada por error en la cuenta de compensación del riel`),
  })))
  await correctRailEntries(marketplace, [
    ['MER-0001', 'Flores Demo Santa Elena', 2_350_000],
    ['MER-0002', 'Café Demo Manila', 1_180_000],
  ].map(([reference, name, pesos]) => ({
    reference, kind: 'merchant', name, pesos,
    original: say(`Sales collected through the instant-payment rail for ${reference}`, `Ventas recaudadas por el riel de pagos inmediatos para ${reference}`),
    replacement: say(`Sales collected by bank transfer for ${reference}`, `Ventas recaudadas por transferencia bancaria para ${reference}`),
    correction: say(`Sales of ${reference} recorded on the rail's clearing account by mistake`,
      `Ventas de ${reference} registradas por error en la cuenta de compensación del riel`),
  })))

  const participants = await simulator('GET', '/participants')
  const participantOf = (organizationId) => participants.items.find((item) => item.reference === organizationId)?.id
  const marketplaceParticipant = participantOf(marketplace)
  if (marketplaceParticipant === undefined) throw new Error(`${MARKETPLACE} is not a participant of the simulator`)

  // Day 1: everything settled so far, with no difference put on purpose.
  if ((await railFiles(marketplaceParticipant)).length === 0) {
    await simulator('PUT', '/settlement/faults/repeated_file', { mode: 'off' })
    await simulator('PUT', `/settlement/requests/${marketplaceParticipant}`,
      { omitted: 0, phantom: 0, altered: 0, duplicate: 0, late: 0 })
    await simulator('POST', '/settlement/day-closes')
  }
  await reconciled(walletCompany, 1)
  await reconciled(marketplace, 1)

  // Day 2: six payments, and one difference of each kind put by the simulator in the marketplace's file.
  if ((await railFiles(marketplaceParticipant)).length === 1) {
    const flowersWallet = await walletRecord(marketplace, 'merchant', 'MER-0001', 'Flores Demo Santa Elena')
    const cafeWallet = await walletRecord(marketplace, 'merchant', 'MER-0002', 'Café Demo Manila')
    const flowersKey = await paymentKey(marketplace, flowersWallet, 'mobile', '3995550201')
    const cafeKey = await paymentKey(marketplace, cafeWallet, 'mobile', '3995550202')
    const toFlowers = (pesos, payerName) => ({ key: { type: 'mobile', value: flowersKey.value }, amount: cop(pesos), payerName })
    const toCafe = (pesos, payerName) => ({ key: { type: 'mobile', value: cafeKey.value }, amount: cop(pesos), payerName })
    await railPayment(marketplace, 'DEMOMKT0007', toFlowers(64_000, payer('Luisa Cadavid', true)))
    await railPayment(marketplace, 'DEMOMKT0008', toCafe(15_500, payer('Andrés Posada', false)))
    await railPayment(marketplace, 'DEMOMKT0009', toFlowers(120_000, payer('Carolina Agudelo', true)))
    await railPayment(marketplace, 'DEMOMKT0010', toCafe(27_300, payer('Esteban Henao', false)))
    await railPayment(marketplace, 'DEMOMKT0011', toFlowers(43_800, payer('Natalia Bedoya', true)))
    await railPayment(marketplace, 'DEMOMKT0012', toCafe(9_900, payer('Jerónimo Arias', false)))
    await simulator('PUT', `/settlement/requests/${marketplaceParticipant}`,
      { omitted: 1, phantom: 1, altered: 1, duplicate: 1, late: 1 })
    await simulator('POST', '/settlement/day-closes')
  }
  await reconciled(walletCompany, 2)
  const second = await reconciled(marketplace, 2)

  // The amount mismatch is resolved by two people; the duplicate is proposed and waits for its approval.
  const operator = await memberSession('operator@example.com')
  const admin = await memberSession('admin@example.com')
  const found = await differencesOf(marketplace, second.id)
  const mismatch = found.find((item) => item.type === 'amount_mismatch')
  if (mismatch !== undefined) {
    const detail = expect(await request('GET', `/reconciliation/differences/${mismatch.id}`, { organization: marketplace }), 200)
    let proposal = detail.adjustments.find((item) => item.status === 'pending' || item.status === 'approved')
    if (proposal === undefined && mismatch.status === 'open') {
      proposal = expect(await operator('POST', `/reconciliation/differences/${mismatch.id}/adjustments`,
        { organization: marketplace, key: 'demo-propose-amount-mismatch',
          body: { note: say('The rail settled another amount for this payment: adjust the clearing account to it.',
            'El riel liquidó otro monto para este pago: ajusta a ese monto la cuenta de compensación.') } }), 201)
    }
    if (proposal !== undefined && proposal.status === 'pending') {
      expect(await admin('POST', `/reconciliation/adjustments/${proposal.id}/approve`,
        { organization: marketplace, key: 'demo-approve-amount-mismatch',
          body: { note: say('Checked against the settlement file.', 'Verificado contra el archivo de liquidación.') } }), 200)
    }
  }
  const duplicate = found.find((item) => item.type === 'duplicate')
  if (duplicate !== undefined && duplicate.status === 'open') {
    const detail = expect(await request('GET', `/reconciliation/differences/${duplicate.id}`, { organization: marketplace }), 200)
    if (detail.adjustments.length === 0) {
      expect(await operator('POST', `/reconciliation/differences/${duplicate.id}/adjustments`,
        { organization: marketplace, key: 'demo-propose-duplicate',
          body: { note: say('The settlement file carries this payment twice: hold the extra amount as unidentified funds.',
            'El archivo de liquidación trae este pago dos veces: deja el monto de más como fondos por identificar.') } }), 201)
    }
  }
  expect(await operator('POST', '/auth/logout'), 204)
  expect(await admin('POST', '/auth/logout'), 204)

  // Day 3: the late line arrives, and its difference closes on its own.
  if ((await railFiles(marketplaceParticipant)).length === 2) {
    await simulator('POST', '/settlement/day-closes')
  }
  await reconciled(walletCompany, 3)
  await reconciled(marketplace, 3)
}

/** Waits until the check answers something other than undefined, asking every half second for up to a minute. */
async function waitFor(description, check) {
  for (let attempt = 0; attempt < 120; attempt++) {
    const found = await check()
    if (found !== undefined) return found
    await pause(500)
  }
  throw new Error(`${description} did not happen in time`)
}

/** Deposits into the organization's account at the simulated bank, once per reference. */
async function bankDeposit(participantId, amount, reference) {
  if (participantId === undefined) throw new Error('the organization is not a participant of the simulator')
  const response = await fetch(`${SIMULATOR}/bank/deposits`, {
    method: 'POST',
    headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
    body: JSON.stringify({ participantId, amount, reference }),
  })
  if (response.status !== 200 && response.status !== 201) {
    throw new Error(`the simulated bank answered ${response.status} to the deposit ${reference}: ${await response.text()}`)
  }
}

/**
 * The wallet's active destination for that bank account, added once. The API shows the account's number masked, with
 * its last four digits: each demo account of a bank ends in its own four.
 */
async function destination(organizationId, wallet, bankCode, accountType, accountNumber) {
  const listed = expect(await request('GET', `/wallets/${wallet.id}/payout-destinations`, { organization: organizationId }), 200)
  const found = listed.items.find((item) => item.status === 'active' && item.bankCode === bankCode &&
    item.accountNumber.endsWith(accountNumber.slice(-4)))
  if (found !== undefined) return found
  return expect(await request('POST', `/wallets/${wallet.id}/payout-destinations`, { organization: organizationId,
    key: `demo-destination-${wallet.holder.externalReference}-${bankCode}-${accountNumber.slice(-4)}`,
    body: { bankCode, accountType, accountNumber } }), 201)
}

/** The wallet's payouts, newest first. */
async function walletPayouts(organizationId, wallet) {
  return expect(await request('GET', `/payouts?walletId=${wallet.id}&limit=200`, { organization: organizationId }), 200).items
}

/** The wallet's payout of that amount to that destination, requested once whatever it became since. */
async function payout(organizationId, wallet, target, pesos) {
  const found = (await walletPayouts(organizationId, wallet))
    .find((item) => item.destination?.id === target.id && item.amount === cop(pesos))
  if (found !== undefined) return found
  return expect(await request('POST', '/payouts', { organization: organizationId,
    key: `demo-payout-${wallet.holder.externalReference}-${target.id}-${pesos}`,
    body: { walletId: wallet.id, destinationId: target.id, amount: cop(pesos) } }), 201)
}

async function payoutNow(organizationId, payoutId) {
  return expect(await request('GET', `/payouts/${payoutId}`, { organization: organizationId }), 200)
}

/** Waits until every payout is in one of these statuses, and returns them as they are then. */
async function payoutsIn(description, entries, statuses) {
  return waitFor(description, async () => {
    const current = await Promise.all(entries.map(([organizationId, item]) => payoutNow(organizationId, item.id)))
    return current.every((item) => statuses.includes(item.status)) ? current : undefined
  })
}

/**
 * Payouts by bank batch and a refund, on the simulated bank and rail. Each organization's account at the bank receives,
 * once, what its 1200 holds as capital. Demo Marketplace SAS pays Flores Demo Santa Elena out twice (one paid, one paid
 * and returned by the bank) and Café Demo Manila once (rejected: the account is closed); a fourth payout of Flores is
 * requested after that batch and left waiting for the next one. Demo Wallet SAS pays one customer out. The bank's day is
 * closed only while a demo payout waits for it, so repeating make demo closes nothing. Then one payment is refunded in
 * part.
 */
async function payoutsAndRefunds(walletCompany, marketplace) {
  const participants = await simulator('GET', '/participants')
  const participantOf = (organizationId) => participants.items.find((item) => item.reference === organizationId)?.id
  await bankDeposit(participantOf(walletCompany), cop(80_000_000), 'DEMO-CAPITAL-CONTRIBUTION')
  await bankDeposit(participantOf(marketplace), cop(25_000_000), 'DEMO-CAPITAL-CONTRIBUTION')
  await simulator('GET', '/bank/faults').then((faults) =>
    Promise.all(faults.items.filter((fault) => fault.mode !== 'off').map((fault) =>
      simulator('PUT', `/bank/faults/${fault.kind}`, { mode: 'off' }))))

  const flowers = await walletRecord(marketplace, 'merchant', 'MER-0001', 'Flores Demo Santa Elena')
  const cafe = await walletRecord(marketplace, 'merchant', 'MER-0002', 'Café Demo Manila')
  const camila = await walletRecord(walletCompany, 'customer', 'CUS-0001', 'Camila Ospina')
  const flowersPaid = await destination(marketplace, flowers, '9001', 'savings', '4005550201')
  const flowersReturned = await destination(marketplace, flowers, '9002', 'checking', '4005550090')
  const cafeClosed = await destination(marketplace, cafe, '9003', 'savings', '4005550004')
  const camilaAccount = await destination(walletCompany, camila, '9001', 'savings', '4005550101')

  const first = [
    [marketplace, await payout(marketplace, flowers, flowersPaid, 500_000)],
    [marketplace, await payout(marketplace, flowers, flowersReturned, 150_000)],
    [marketplace, await payout(marketplace, cafe, cafeClosed, 200_000)],
    [walletCompany, await payout(walletCompany, camila, camilaAccount, 100_000)],
  ]
  // A cut takes them into a batch; the worker sends it to the bank within seconds.
  for (const organizationId of [marketplace, walletCompany]) {
    const waiting = first.filter(([owner, item]) => owner === organizationId && item.status === 'requested')
    if (waiting.length > 0) {
      const cut = await request('POST', '/payouts/batches', { organization: organizationId })
      if (cut.status !== 200 && cut.status !== 201) throw new Error(`closing the demo batch answered ${cut.status}`)
    }
  }
  let current = await payoutsIn('the demo batches reaching the bank', first, ['sent', 'paid', 'rejected', 'returned'])
  if (current.some((item) => item.status === 'sent')) {
    await simulator('POST', '/bank/day-closes')
    current = await payoutsIn('the bank answering the demo batches', first, ['paid', 'rejected', 'returned'])
  }
  // The payout to the account ending in 0090 was paid; the bank returns it at its next close.
  const toReturn = current.find((item) => item.destination?.accountNumber?.endsWith('0090') === true)
  if (toReturn !== undefined && toReturn.status === 'paid') {
    await simulator('POST', '/bank/day-closes')
    await payoutsIn('the bank returning the demo payout', [[marketplace, toReturn]], ['returned'])
  }
  // Requested after that batch, it waits for the next cut, or for someone to close the batch from the panel.
  await payout(marketplace, flowers, flowersPaid, 120_000)

  // A refund of part of a payment Flores received, back to its payer through the rail.
  const payments = expect(await request('GET', '/payments?limit=200', { organization: marketplace }), 200).items
  const refunded = payments.find((item) => item.endToEndId === 'DEMOMKT0002')
  if (refunded !== undefined && refunded.status === 'completed' && refunded.refundedAmount + refunded.refundPendingAmount === 0) {
    expect(await request('POST', `/payments/${refunded.id}/refunds`, { organization: marketplace, key: 'demo-refund-DEMOMKT0002',
      body: { amount: cop(20_000), reason: 'goods_returned' } }), 201)
  }
}

/**
 * Where the services reach the simulator: by its name on the local stack's network, and by its Service's name on the
 * local cluster (LEDGER_SIMULATOR_URL, given by make demo ON=cluster), the receiver each allows webhooks to (ADR 170).
 */
const RECEIVERS = `${process.env.LEDGER_SIMULATOR_URL ?? 'http://simulator:8080'}/webhooks`

/**
 * The organization's webhook destination to a test receiver of the simulator, subscribed to every type of payments
 * (with their returns and refunds) and of payouts, created once and found by its address afterwards. The secret, shown
 * only when the destination is created or rotated, goes to the receiver; when the receiver has none (a first run that
 * stopped half-way), the secret is rotated once more and given to it.
 */
async function webhookDestination(organizationId, receiver, description) {
  const url = `${RECEIVERS}/${receiver}`
  const listed = expect(await request('GET', '/webhooks', { organization: organizationId }), 200)
  let destination = listed.items.find((item) => item.url === url)
  if (destination === undefined) {
    const types = expect(await request('GET', '/webhooks/event-types', { organization: organizationId }), 200)
    destination = expect(await request('POST', '/webhooks', { organization: organizationId, key: `demo-webhook-${receiver}`,
      body: { url, description, eventTypes: types.items.map((item) => item.type) } }), 201)
    if (destination.secret !== undefined) {
      await simulator('PUT', `/webhook-receivers/${receiver}`, { secret: destination.secret })
    }
  }
  const receivers = await simulator('GET', '/webhook-receivers')
  if (!receivers.items.some((item) => item.name === receiver && item.secretSet)) {
    const rotated = expect(await request('POST', `/webhooks/${destination.id}/secret`, { organization: organizationId }), 200)
    await simulator('PUT', `/webhook-receivers/${receiver}`, { secret: rotated.secret })
  }
  return destination
}

/** Whether the fee in force is this one: on, with the same rate, fixed part and bounds. */
function sameFee(current, wanted) {
  return current !== null && current.enabled && current.rate === wanted.rate && current.fixedAmount === wanted.fixedAmount
    && current.minimumAmount === wanted.minimumAmount && current.maximumAmount === wanted.maximumAmount
}

try {
  await main()
  console.log('Demo data loaded.')
} catch (failure) {
  console.error(`Demo data: ${failure.message}`)
  process.exitCode = 1
}
