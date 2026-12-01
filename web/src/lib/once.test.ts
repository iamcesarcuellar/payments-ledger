import { describe, expect, it } from 'vitest'
import { once } from './api'

/** A write whose answer the test decides when to give. */
function pending<T>(): { promise: Promise<T>; resolve: (value: T) => void; reject: (error: Error) => void } {
  let resolve: (value: T) => void = () => undefined
  let reject: (error: Error) => void = () => undefined
  const promise = new Promise<T>((done, fail) => {
    resolve = done
    reject = fail
  })
  return { promise, resolve, reject }
}

describe('a write asked for again while it is on its way', () => {
  it('is sent once, and both asks get its answer', async () => {
    const answer = pending<string>()
    let sent = 0
    const write = () => {
      sent++
      return answer.promise
    }
    const first = once(['POST', '/wallets', 'org', 'key', { name: 'A' }], write)
    const second = once(['POST', '/wallets', 'org', 'key', { name: 'A' }], write)
    answer.resolve('wallet')
    await expect(first).resolves.toBe('wallet')
    await expect(second).resolves.toBe('wallet')
    expect(sent).toBe(1)
  })

  it('is a new request once the answer has come', async () => {
    let sent = 0
    const write = () => {
      sent++
      return Promise.resolve(sent)
    }
    await expect(once(['POST', '/holds/1/release'], write)).resolves.toBe(1)
    await expect(once(['POST', '/holds/1/release'], write)).resolves.toBe(2)
  })

  it('shares a refusal too, and then lets the write be asked for again', async () => {
    const answer = pending<string>()
    let sent = 0
    const write = () => {
      sent++
      return sent === 1 ? answer.promise : Promise.resolve('second')
    }
    const first = once(['POST', '/payouts'], write)
    const second = once(['POST', '/payouts'], write)
    answer.reject(new Error('refused'))
    await expect(first).rejects.toThrow('refused')
    await expect(second).rejects.toThrow('refused')
    await expect(once(['POST', '/payouts'], write)).resolves.toBe('second')
    expect(sent).toBe(2)
  })

  it('never joins two different writes', async () => {
    let sent = 0
    const write = () => {
      sent++
      return Promise.resolve(sent)
    }
    await Promise.all([
      once(['POST', '/wallets', 'org', 'key-1', { name: 'A' }], write),
      once(['POST', '/wallets', 'org', 'key-2', { name: 'A' }], write),
      once(['POST', '/wallets', 'other', 'key-1', { name: 'A' }], write),
      once(['POST', '/wallets', 'org', 'key-1', { name: 'B' }], write),
    ])
    expect(sent).toBe(4)
  })
})
