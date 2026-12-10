import { describe, expect, it } from 'vitest'
import i18n, { LANGUAGES } from '@/i18n'

/** Every language the panel has, each with its file of texts (locales.test.ts). */
const CODES = LANGUAGES.map(({ code }) => code)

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
  es: {
    'tokens.note': /Sus solicitudes tienen un límite: pasado ese límite, la API responde 429 y dice cuánto esperar\./,
    'walletQr.simulatedOnly': /las aplicaciones de pago reales no pueden pagarlos\./,
    'dashboard.management': /La mayoría de las cifras llevan a la pantalla que las muestra\./,
  },
}

/** A count's words, for one, for several and for a million, as each language says them. */
const COUNTS: Record<string, Record<string, { one: string; several: string; million: string }>> = {
  en: {
    'settlement.count': { one: '1 operation', several: '2 operations', million: '1000000 operations' },
    'counts.entries': { one: '1 entry', several: '2 entries', million: '1000000 entries' },
    'counts.batches': { one: '1 batch', several: '2 batches', million: '1000000 batches' },
    'counts.filesPublished': {
      one: '1 file published',
      several: '2 files published',
      million: '1000000 files published',
    },
  },
  // Spanish counts a million of something apart: «1000000 de operaciones».
  es: {
    'settlement.count': { one: '1 operación', several: '2 operaciones', million: '1000000 de operaciones' },
    'counts.entries': { one: '1 asiento', several: '2 asientos', million: '1000000 de asientos' },
    'counts.batches': { one: '1 lote', several: '2 lotes', million: '1000000 de lotes' },
    'counts.payoutsRejected': { one: '1 rechazada', several: '2 rechazadas', million: '1000000 rechazadas' },
  },
}

/** Sentences that count several things, each thing one: every word of them in the singular. */
const ONE_OF_EACH: Record<string, string[]> = {
  en: [
    '1 entry, 1 line',
    'The chain is intact: 1 seal and 1 entry recomputed from the ledger as it is now.',
    'Last close, today: 1 file, 1 line, 1 difference put on purpose.',
    'Last close, today: 1 batch, 1 paid, 1 rejected, 1 returned, 1 file published.',
    '#7 closed with 1 payout.',
  ],
  es: [
    '1 asiento, 1 línea',
    'La cadena está intacta: 1 sello y 1 asiento recalculados a partir del libro mayor tal como está ahora.',
    'Último cierre, today: 1 archivo, 1 línea, 1 diferencia puesta a propósito.',
    'Último cierre, today: 1 lote, 1 dispersión pagada, 1 rechazada, 1 devuelta, 1 archivo publicado.',
    'Lote #7 cerrado con 1 dispersión.',
  ],
}

describe('a sentence that counts several things says one of each in the singular', () => {
  it.each(CODES)('in %s', (language) => {
    const t = i18n.getFixedT(language)
    const one = (thing: string) => t(`counts.${thing}`, { count: 1 })
    expect(ONE_OF_EACH).toHaveProperty(language)
    expect([
      t('seal.entryCount', { entries: one('entries'), lines: one('lines') }),
      t('seals.verification.intact', { seals: one('seals'), entries: one('entries') }),
      t('simulator.settlement.day.lastClose', {
        date: 'today',
        files: one('files'),
        lines: one('lines'),
        differences: one('differencesOnPurpose'),
      }),
      t('simulator.bank.day.lastClose', {
        date: 'today',
        batches: one('batches'),
        paid: one('payoutsPaid'),
        rejected: one('payoutsRejected'),
        returned: one('payoutsReturned'),
        published: one('filesPublished'),
      }),
      t('payouts.closeNow.made', { count: 1, numbers: '#7', payouts: one('payouts') }),
    ]).toEqual(ONE_OF_EACH[language])
  })
})

describe('what is counted agrees with its number', () => {
  it.each(CODES)('in %s', (language) => {
    const t = i18n.getFixedT(language)
    expect(COUNTS).toHaveProperty(language)
    for (const [key, { one, several, million }] of Object.entries(COUNTS[language] ?? {})) {
      expect([t(key, { count: 1 }), t(key, { count: 2 }), t(key, { count: 1_000_000 })], key).toEqual([
        one,
        several,
        million,
      ])
    }
  })
})

describe('what the panel says of the product is so', () => {
  it.each(CODES)('in %s', (language) => {
    const t = i18n.getFixedT(language)
    expect(SAYS).toHaveProperty(language)
    for (const [key, words] of Object.entries(SAYS[language] ?? {})) {
      expect(t(key), key).toMatch(words)
    }
  })
})
