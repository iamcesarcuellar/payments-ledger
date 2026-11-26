import type { TFunction } from 'i18next'
import type { Account, LineAccount } from './types'

/** Wallet groups hold only the accounts that wallets create; nothing else may be created inside them. */
export const WALLET_GROUP_PURPOSES: readonly string[] = ['customer_wallets', 'merchant_wallets']

/** System accounts are named by their purpose, in the reader's language; the others by the name they were given. */
export function accountName(t: TFunction, account: Account): string {
  if (account.origin === 'system' && account.purpose !== null) {
    return t(`accountPurposes.${account.purpose}`)
  }
  return account.name
}

/** The same rule for the account of a line, which arrives without the rest of the account. */
export function lineAccountName(t: TFunction, account: LineAccount): string {
  if (account.origin === 'system' && account.purpose !== null) {
    return t(`accountPurposes.${account.purpose}`)
  }
  return account.name ?? account.id
}

export interface AccountNode {
  account: Account
  children: AccountNode[]
}

/** The chart as a tree. The API lists it in code order, which the siblings keep. */
export function buildTree(accounts: Account[]): AccountNode[] {
  const nodes = new Map<string, AccountNode>()
  for (const account of accounts) {
    nodes.set(account.id, { account, children: [] })
  }
  const roots: AccountNode[] = []
  for (const node of nodes.values()) {
    const parent = node.account.parentId === null ? undefined : nodes.get(node.account.parentId)
    if (parent === undefined) {
      roots.push(node)
    } else {
      parent.children.push(node)
    }
  }
  return roots
}
