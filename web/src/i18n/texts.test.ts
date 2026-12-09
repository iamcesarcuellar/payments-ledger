import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'

/**
 * What the panel says of the product that once was not so, as each of its languages says it. A language that is not here
 * fails: whoever translates these texts looks at the product too.
 */
const SAYS: Record<string, Record<string, RegExp>> = {
  en: {
    // Past a token's limit, the API answers 429 and says how long to wait (ADR 161).
    'tokens.note': /Its requests have a limit: past it, the API answers 429 and says how long to wait\./,
    // A real app may read one of the simulated rail's codes; what it cannot do is pay it (ADR 41).
    'walletQr.simulatedOnly': /real payment apps cannot pay them\./,
    // The lines of the customer funds lead nowhere: not every figure of the dashboard is a link.
    'dashboard.management': /Most figures link to the screen that shows them\./,
  },
}

/** A count's words, for one and for several, as each language says them. */
const COUNTS: Record<string, Record<string, { one: string; several: string }>> = {
  en: { 'settlement.count': { one: '1 operation', several: '2 operations' } },
}

describe('what is counted agrees with its number', () => {
  it.each(Object.keys(i18n.options.resources ?? {}))('in %s', (language) => {
    const t = i18n.getFixedT(language)
    expect(COUNTS).toHaveProperty(language)
    for (const [key, { one, several }] of Object.entries(COUNTS[language] ?? {})) {
      expect([t(key, { count: 1 }), t(key, { count: 2 })], key).toEqual([one, several])
    }
  })
})

describe('what the panel says of the product is so', () => {
  it.each(Object.keys(i18n.options.resources ?? {}))('in %s', (language) => {
    const t = i18n.getFixedT(language)
    expect(SAYS).toHaveProperty(language)
    for (const [key, words] of Object.entries(SAYS[language] ?? {})) {
      expect(t(key), key).toMatch(words)
    }
  })
})
