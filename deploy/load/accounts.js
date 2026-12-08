// Hot accounts against spread ones: the same transfers at the same rate, LOAD_RATE a second for LOAD_DURATION, in three
// turns of one organization. What changes is which accounts they touch (ADR 22):
//   spread   two wallets, spread over all of the organization's;
//   system   a wallet and the organization's own bank account, the same one every time: an account of the system, with no
//            limit on its balance, which no transfer locks;
//   wallet   a wallet and one wallet, the same one every time: an account that may not go below zero, whose row every
//            transfer locks until it commits.
// The objectives judge the first two. The third is the measure of what the second would be if the system's accounts were
// locked as the wallets are: all the traffic of an organization waiting in one line. It is said, and not judged.
import { DURATION, RATE, base, constant, entry, money, pair, turn } from './ledger.js'

export { handleSummary, prepare as setup } from './ledger.js'

const turns = ['spread', 'system', 'wallet']
const seconds = Number.parseInt(DURATION, 10)
const pause = Number(__ENV.LOAD_PAUSE || 20)

export const options = {
  ...base,
  scenarios: Object.fromEntries(
    turns.map((name, index) => [
      name,
      { ...constant(RATE, `${seconds}s`, `${index * (seconds + pause)}s`)(1), exec: name },
    ]),
  ),
}

/** Back and forth: the account's balance ends where it started. */
function exchange(ledger, number, one, other, kind) {
  const [debit, credit] = number % 2 === 0 ? [one, other] : [other, one]
  const body = entry('Load transfer', debit, credit, 1_000 + (number % 50_000))
  money(ledger, 'transfer', '/api/v1/entries', body, undefined, kind)
}

export function spread(data) {
  const { number, ledger } = first(data)
  const [one, other] = pair(ledger, number)
  exchange(ledger, number, one.account, other.account)
}

export function system(data) {
  const { number, ledger } = first(data)
  exchange(ledger, number, ledger.bank, pair(ledger, number)[0].account)
}

export function wallet(data) {
  const { number, ledger } = first(data)
  const [hot, ...others] = ledger.customers
  exchange(ledger, number, hot.account, others[(number * 7919) % others.length].account, 'contended')
}

/** Every turn in the first organization: the accounts are all that changes. */
function first(data) {
  return { number: turn(data).number, ledger: data.organizations[0] }
}
