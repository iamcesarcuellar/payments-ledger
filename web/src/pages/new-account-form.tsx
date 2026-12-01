import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ErrorState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { accountName, WALLET_GROUP_PURPOSES } from '@/lib/accounts'
import { api } from '@/lib/api'
import { useIdempotencyKey } from '@/lib/idempotency'
import { queryKeys, useCurrencies } from '@/lib/queries'
import {
  BALANCE_CONSTRAINTS,
  type Account,
  type AccountKind,
  type BalanceConstraint,
  type Organization,
} from '@/lib/types'

interface CreateAccountBody {
  parentId: string
  code: string
  name: string
  kind: AccountKind
  currency?: string
  balanceConstraint?: BalanceConstraint
}

/** A new account of the organization's own, inside an active group that is not a wallet group. */
export function NewAccountForm({
  organization,
  accounts,
  onCancel,
  onCreated,
}: {
  organization: Organization
  accounts: Account[]
  onCancel: () => void
  onCreated: (account: Account) => void
}) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const currencies = useCurrencies(organization.id)
  const parents = accounts.filter(
    (account) =>
      account.kind === 'group' &&
      account.status === 'active' &&
      !(account.purpose !== null && WALLET_GROUP_PURPOSES.includes(account.purpose)),
  )
  const [parentId, setParentId] = useState(parents[0]?.id ?? '')
  const parent = parents.find((account) => account.id === parentId)
  const [kind, setKind] = useState<AccountKind>('posting')
  const [code, setCode] = useState(parent === undefined ? '' : `${parent.code}.`)
  const [name, setName] = useState('')
  const [currency, setCurrency] = useState('COP')
  const [constraint, setConstraint] = useState<BalanceConstraint>('none')
  const idempotency = useIdempotencyKey()

  const create = useMutation({
    mutationFn: (body: CreateAccountBody) =>
      api<Account>('/accounts', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor(body),
      }),
    onSuccess: async (account) => {
      idempotency.renew()
      await queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) })
      onCreated(account)
    },
  })

  // The code starts with the parent's code; what was typed after it survives a change of parent.
  const changeParent = (nextId: string) => {
    const next = parents.find((account) => account.id === nextId)
    const prefix = parent === undefined ? '' : `${parent.code}.`
    const segment = code.startsWith(prefix) ? code.slice(prefix.length) : ''
    setParentId(nextId)
    setCode(next === undefined ? segment : `${next.code}.${segment}`)
  }

  return (
    <Card>
      <CardHeader title={t('accounts.form.title')} description={t('accounts.form.hint')} />
      <CardBody>
        <form
          className="flex flex-col gap-4"
          onSubmit={(event) => {
            event.preventDefault()
            const body: CreateAccountBody = { parentId, code, name, kind }
            if (kind === 'posting') {
              body.currency = currency
              body.balanceConstraint = constraint
            }
            create.mutate(body)
          }}
        >
          <div className="grid gap-4 md:grid-cols-2">
            <Field label={t('accounts.form.parent')} htmlFor="accountParent">
              <Select
                id="accountParent"
                required
                value={parentId}
                onChange={(event) => changeParent(event.target.value)}
              >
                {parents.map((account) => (
                  <option key={account.id} value={account.id}>
                    {t('common.codeAndName', { code: account.code, name: accountName(t, account) })}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label={t('accounts.form.kind')} htmlFor="accountKind">
              <Select id="accountKind" value={kind} onChange={(event) => setKind(event.target.value as AccountKind)}>
                <option value="posting">{t('accountKinds.posting')}</option>
                <option value="group">{t('accountKinds.group')}</option>
              </Select>
            </Field>
            <Field label={t('accounts.form.code')} htmlFor="accountCode">
              <Input
                id="accountCode"
                required
                maxLength={64}
                className="font-mono"
                value={code}
                onChange={(event) => setCode(event.target.value.toUpperCase())}
              />
            </Field>
            <Field label={t('accounts.form.name')} htmlFor="accountName">
              <Input
                id="accountName"
                required
                maxLength={120}
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </Field>
            {kind === 'posting' && (
              <>
                <Field label={t('accounts.form.currency')} htmlFor="accountCurrency">
                  <Select id="accountCurrency" value={currency} onChange={(event) => setCurrency(event.target.value)}>
                    {(currencies.data?.items ?? []).map((option) => (
                      <option key={option.code} value={option.code}>
                        {t('common.codeAndName', {
                          code: option.code,
                          name: t(`currencies.${option.code}`, { defaultValue: option.code }),
                        })}
                      </option>
                    ))}
                  </Select>
                </Field>
                <Field label={t('accounts.form.constraint')} htmlFor="accountConstraint">
                  <Select
                    id="accountConstraint"
                    value={constraint}
                    onChange={(event) => setConstraint(event.target.value as BalanceConstraint)}
                  >
                    {BALANCE_CONSTRAINTS.map((option) => (
                      <option key={option} value={option}>
                        {t(`balanceConstraints.${option}`)}
                      </option>
                    ))}
                  </Select>
                </Field>
              </>
            )}
          </div>
          {create.isError && <ErrorState of={create} />}
          <div className="flex items-center gap-3">
            <Button type="submit" disabled={create.isPending || parent === undefined}>
              {create.isPending ? t('accounts.form.submitting') : t('accounts.form.submit')}
            </Button>
            <Button variant="ghost" onClick={onCancel}>
              {t('common.cancel')}
            </Button>
          </div>
        </form>
      </CardBody>
    </Card>
  )
}
