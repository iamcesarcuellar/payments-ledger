import { useCallback, useRef } from 'react'

/** A random UUID, also where the page is not a secure context and crypto.randomUUID is missing. */
function randomKey(): string {
  if (typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = ((bytes[6] ?? 0) & 0x0f) | 0x40
  bytes[8] = ((bytes[8] ?? 0) & 0x3f) | 0x80
  const hex = Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}

/**
 * The Idempotency-Key of one form. The key is made when the form opens and sent again with every retry
 * of the same submission (a double click, a lost answer), so the server executes it at most once. A
 * submission with other content gets a new key, and so does the next one after a success (renew).
 */
export function useIdempotencyKey(): { keyFor: (body: unknown) => string; renew: () => void } {
  const current = useRef<{ key: string; body: string | null } | null>(null)
  if (current.current === null) {
    current.current = { key: randomKey(), body: null }
  }
  const keyFor = useCallback((body: unknown) => {
    const serialized = JSON.stringify(body ?? null)
    const state = current.current ?? { key: randomKey(), body: null }
    if (state.body !== null && state.body !== serialized) {
      current.current = { key: randomKey(), body: serialized }
    } else {
      current.current = { key: state.key, body: serialized }
    }
    return current.current.key
  }, [])
  const renew = useCallback(() => {
    current.current = { key: randomKey(), body: null }
  }, [])
  return { keyFor, renew }
}
