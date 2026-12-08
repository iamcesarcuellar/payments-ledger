// The spike: the mixed operations at LOAD_RATE requests a second, then LOAD_PEAK times that rate, reached in five seconds
// and kept for LOAD_DURATION, then LOAD_RATE again, for as long as before.
import { DURATION, RATE, base, mixed, ramping } from './ledger.js'

export { captures, handleSummary, payments, payouts, prepare as setup, reads, transfers } from './ledger.js'

const peak = RATE * Number(__ENV.LOAD_PEAK || 4)

export const options = {
  ...base,
  scenarios: mixed(
    ramping(RATE, [
      ['60s', RATE],
      ['5s', peak],
      [DURATION, peak],
      ['5s', RATE],
      ['60s', RATE],
    ]),
  ),
}
