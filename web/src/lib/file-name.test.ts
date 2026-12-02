import { describe, expect, it } from 'vitest'
import { fileName } from './api'

describe('the name a download is saved under', () => {
  it('keeps the name the API gives when it is plain', () => {
    expect(fileName('statement-1105-2026-11-01-now.csv', 'statement.csv')).toBe('statement-1105-2026-11-01-now.csv')
  })

  it('names no folder, whatever the name says', () => {
    expect(fileName('../../etc/passwd', 'statement.csv')).toBe('etc-passwd')
    expect(fileName('C:\\Windows\\win.ini', 'statement.csv')).toBe('C-Windows-win.ini')
  })

  it('keeps nothing a shell or a header could take for something else', () => {
    expect(fileName('report"; filename=run.exe', 'statement.csv')).toBe('report-filename-run.exe')
    expect(fileName('a\r\nSet-Cookie: x=1', 'statement.csv')).toBe('a-Set-Cookie-x-1')
  })

  it('falls back when nothing of the name is left, or there was none', () => {
    expect(fileName('...', 'trial-balance.csv')).toBe('trial-balance.csv')
    expect(fileName(undefined, 'trial-balance.csv')).toBe('trial-balance.csv')
  })
})
