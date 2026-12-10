import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { ApiError } from './api'
import { FormKeys, randomKey } from './idempotency'
import { can, type MenuGroup, visibleGroups } from './permissions'
import { problemMessage } from './problems'
import { differenceState, differenceStateTone, differenceTone, fileTone } from './reconciliation'
import { DIFFERENCE_TYPES, type Permission, type ReconciliationDifference } from './types'

const t = i18n.t.bind(i18n)
const BASE = 'https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#'

describe('idempotency keys of a form', () => {
  it('sends the same key again for the same content, until a success renews it', () => {
    let next = 0
    const keys = new FormKeys(() => `key-${String(++next)}`)
    const body = { amount: 100, walletId: 'w' }
    expect(keys.keyFor(body)).toBe('key-1')
    expect(keys.keyFor({ ...body })).toBe('key-1')
    keys.renew()
    expect(keys.keyFor(body)).toBe('key-2')
  })

  it('gives other content a new key, so one key never stands for two requests', () => {
    let next = 0
    const keys = new FormKeys(() => `key-${String(++next)}`)
    expect(keys.keyFor({ amount: 100 })).toBe('key-1')
    expect(keys.keyFor({ amount: 200 })).toBe('key-2')
    expect(keys.keyFor({ amount: 200 })).toBe('key-2')
  })

  it('makes keys the API takes: random UUIDs', () => {
    const key = randomKey()
    expect(key).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/)
    expect(randomKey()).not.toBe(key)
  })
})

describe('problems read by their type', () => {
  it('says each problem in the reader’s language, by the identifier after the type’s #', () => {
    const problem = new ApiError(422, {
      type: `${BASE}insufficient-funds`,
      title: 'Insufficient funds',
      currency: 'COP',
    })
    expect(problem.code).toBe('insufficient-funds')
    expect(problemMessage(t, problem)).toBe(
      'An account that may not go negative does not have enough COP available for this entry: part of its balance may be held.',
    )
  })

  it('picks the variant a hold’s status asks for, and falls back to a sentence for an unknown type', () => {
    const notActive = new ApiError(409, { type: `${BASE}hold-not-active`, holdStatus: 'captured' })
    expect(problemMessage(t, notActive)).toBe(t('problems.hold-not-active', { context: 'captured' }))
    const unknown = new ApiError(418, { type: `${BASE}a-type-nobody-wrote` })
    expect(problemMessage(t, unknown)).toBe(t('problems.unknown'))
  })

  it('tells an untyped answer by its status, and a failure without an answer as the network', () => {
    expect(new ApiError(404, {}).code).toBe('http-404')
    expect(problemMessage(t, new TypeError('Failed to fetch'))).toBe(t('problems.network'))
  })
})

describe('where a reconciliation difference stands', () => {
  it('has the tone of its type while it is open, and the tone of what is settled once it is closed', () => {
    for (const type of DIFFERENCE_TYPES) {
      expect(differenceStateTone({ type, status: 'open' })).toBe(differenceTone(type))
      expect(differenceStateTone({ type, status: 'closed' })).toBe(fileTone('reconciled'))
    }
  })

  it('says that an open difference waits for the approval of its adjustment, when one waits', () => {
    const open: ReconciliationDifference = {
      id: '0193a4b2-0000-7000-8000-000000000001',
      type: 'amount_mismatch',
      amount: 150_000,
      currency: 'COP',
      reference: null,
      fileId: '0193a4b2-0000-7000-8000-000000000002',
      status: 'open',
      closedHow: null,
      lateByMs: null,
      cause: null,
      undoesDifferenceId: null,
      dueAt: '2026-12-02T10:00:00Z',
      openedAt: '2026-12-01T10:00:00Z',
      closedAt: null,
    }
    expect(differenceState(t, open)).toBe('Open')
    expect(differenceState(t, open, true)).toBe('Open: its adjustment waits for approval')
    expect(differenceState(t, { ...open, status: 'closed', closedHow: 'adjusted' }, true)).toBe(
      'Closed by an adjustment',
    )
  })
})

describe('permissions of the menu', () => {
  const groups: MenuGroup<{ to: string; permission?: Permission }>[] = [
    {
      id: 'ledger',
      items: [
        { to: '/accounts', permission: 'accounts.view' },
        { to: '/tokens', permission: 'tokens.view' },
      ],
    },
    { id: 'integrations', items: [{ to: '/webhooks', permission: 'webhooks.view' }] },
    { id: 'organization', items: [{ to: '/organization' }] },
  ]

  it('shows an entry only to whoever holds its permission, and always one that needs none', () => {
    expect(can(['accounts.view'], 'accounts.view')).toBe(true)
    expect(can(['accounts.view'], 'tokens.view')).toBe(false)
    expect(can(undefined, 'accounts.view')).toBe(false)
    expect(can(undefined)).toBe(true)
  })

  it('leaves out a group with no entry left, and keeps the order of groups and entries', () => {
    const viewer = visibleGroups(groups, ['accounts.view'])
    expect(viewer.map((group) => group.id)).toEqual(['ledger', 'organization'])
    expect(viewer[0]?.items.map((item) => item.to)).toEqual(['/accounts'])
    const owner = visibleGroups(groups, ['accounts.view', 'tokens.view', 'webhooks.view'])
    expect(owner.flatMap((group) => group.items.map((item) => item.to))).toEqual([
      '/accounts',
      '/tokens',
      '/webhooks',
      '/organization',
    ])
  })
})
