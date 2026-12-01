import { useCallback, useState } from 'react'

/** A random UUID, also where the page is not a secure context and crypto.randomUUID is missing. */
export function randomKey(): string {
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
 * The Idempotency-Key of one form. The key is made when the form opens and sent again with every retry of the same
 * submission (a double click, a lost answer), so the server executes it at most once. A submission with other content
 * gets a new key, and so does the next one after a success (renew).
 */
export class FormKeys {
  private key: string
  private body: string | null = null

  constructor(private readonly random: () => string = randomKey) {
    this.key = random()
  }

  /** The key of a submission of this content: the same as the last one's when the content is the same. */
  keyFor(body: unknown): string {
    const serialized = JSON.stringify(body ?? null)
    if (this.body !== null && this.body !== serialized) {
      this.key = this.random()
    }
    this.body = serialized
    return this.key
  }

  /** A new key for the next submission, after a success. */
  renew(): void {
    this.key = this.random()
    this.body = null
  }
}

/** The keys of one form, for as long as the form is on the screen. */
export function useIdempotencyKey(): { keyFor: (body: unknown) => string; renew: () => void } {
  const [keys] = useState(() => new FormKeys())
  const keyFor = useCallback((body: unknown) => keys.keyFor(body), [keys])
  const renew = useCallback(() => {
    keys.renew()
  }, [keys])
  return { keyFor, renew }
}
