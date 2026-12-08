// The sustained load: the mixed operations arriving at one rate, LOAD_RATE requests a second, for LOAD_DURATION. The steps
// of make load run it again at a higher rate each time.
import { DURATION, RATE, base, constant, mixed } from './ledger.js'

export { captures, handleSummary, payments, payouts, prepare as setup, reads, transfers } from './ledger.js'

export const options = { ...base, scenarios: mixed(constant(RATE, DURATION)) }
