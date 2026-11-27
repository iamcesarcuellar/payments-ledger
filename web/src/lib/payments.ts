import type { TFunction } from 'i18next'

/** A key type as the rail delivered it, through its translation when it is one of the ledger's types. */
export function keyTypeName(t: TFunction, type: string): string {
  return t(`keyTypes.${type}`, { defaultValue: type })
}
