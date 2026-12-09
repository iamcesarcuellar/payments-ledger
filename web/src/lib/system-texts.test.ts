import { describe, expect, it } from 'vitest'
import i18n, { LANGUAGES } from '@/i18n'
import { systemText } from './system-texts'

const SHAPES = (i18n.getResourceBundle('en', 'translation') as { systemTexts: Record<string, string> }).systemTexts

/** A shape with each of its places filled with a value of no shape of its own, as the backend fills it. */
function filled(shape: string): { text: string; values: Record<string, string> } {
  const values: Record<string, string> = {}
  const text = shape.replace(/\{\{\s*(\w+)\s*\}\}/g, (_, place: string) => {
    values[place] = `9f3c${String(Object.keys(values).length)}`
    return values[place]
  })
  return { text, values }
}

describe('the texts the backend writes in English, in the reader’s language', () => {
  it('has shapes, each with its own words, and words between any two of its places', () => {
    expect(Object.keys(SHAPES).length).toBeGreaterThan(0)
    for (const [key, shape] of Object.entries(SHAPES)) {
      expect(shape.replace(/\{\{\s*\w+\s*\}\}/g, '').trim(), key).not.toBe('')
      // Two places side by side cannot be told apart in a text: where one value ends and the other begins is not written.
      expect(shape, key).not.toMatch(/\}\}\{\{/)
    }
  })

  it.each(LANGUAGES.map(({ code }) => code))('says each shape in %s with the values the backend gave', (language) => {
    const t = i18n.getFixedT(language)
    for (const [key, shape] of Object.entries(SHAPES)) {
      const { text, values } = filled(shape)
      expect(systemText(t, text), key).toBe(t(`systemTexts.${key}`, values))
    }
  })

  it('leaves English as the backend wrote it', () => {
    const t = i18n.getFixedT('en')
    for (const shape of Object.values(SHAPES)) {
      const { text } = filled(shape)
      expect(systemText(t, text)).toBe(text)
    }
  })

  it('says each value that has a shape of its own in the reader’s language too', () => {
    const t = i18n.getFixedT('es')
    expect(systemText(t, 'Payout to an account at bank 9001 cancelled: the wallet was closed')).toBe(
      'Dispersión a una cuenta en el banco 9001 cancelada: la billetera estaba cerrada',
    )
    expect(systemText(t, 'Payout to an account at Banco Simulado Uno')).toBe(
      'Dispersión a una cuenta en Banco Simulado Uno',
    )
    expect(systemText(t, 'Reconciliation adjustment: amount mismatch of rail reference 4f1a (settlement file 2)')).toBe(
      'Ajuste de conciliación de la referencia del riel 4f1a: monto distinto (archivo de liquidación 2)',
    )
    expect(systemText(t, 'Reconciliation adjustment: missing in rail of a ledger line without a rail reference')).toBe(
      'Ajuste de conciliación de una línea del libro mayor sin referencia del riel: falta en el riel',
    )
  })

  it('shows a text of no known shape, such as one a person wrote, as it arrived', () => {
    const t = i18n.getFixedT('es')
    expect(systemText(t, 'Arriendo de la oficina, diciembre')).toBe('Arriendo de la oficina, diciembre')
    expect(systemText(t, '')).toBe('')
    expect(systemText(t, null)).toBe('')
  })
})
