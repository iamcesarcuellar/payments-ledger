import { describe, expect, it } from 'vitest'
import { formatDate, formatDateTime } from './format'

// The tools' container runs in UTC: the reader's time zone in these tests.
describe('dates from the API, in UTC, shown in the reader’s language and time zone', () => {
  it('formats a day and an instant in the reader’s language', () => {
    expect(formatDate('2026-12-01T15:04:05.120Z', 'en')).toBe('Dec 1, 2026')
    expect(formatDateTime('2026-12-01T15:04:05.120Z', 'en')).toBe('Dec 1, 2026, 3:04 PM')
    // In Spanish, as it is written in Colombia: the day before the month. The spaces inside are the ones that do not break
    // a line.
    expect(formatDate('2026-12-01T15:04:05.120Z', 'es-CO')).toBe('1/12/2026')
    expect(formatDateTime('2026-12-01T15:04:05.120Z', 'es-CO').replace(/\s/g, ' ')).toBe('1/12/2026, 3:04 p. m.')
  })

  it('formats the last millisecond of a day on that day', () => {
    expect(formatDate('2026-12-31T23:59:59.999Z', 'en')).toBe('Dec 31, 2026')
  })
})
