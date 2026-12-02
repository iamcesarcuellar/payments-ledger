import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { DetailList } from '@/components/detail-list'
import { KeyStatusBadge } from '@/components/payment-status-badge'
import { QrImage } from '@/components/qr-image'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { formatMoney, minorUnitsOf, parseAmount, toJsonAmount } from '@/lib/money'
import { queryKeys, useCurrencies, useWalletKeys } from '@/lib/queries'
import {
  DOCUMENT_TYPES,
  KEY_TYPES,
  type DocumentType,
  type KeyType,
  type Organization,
  type QrCode,
  type Wallet,
  type WalletKey,
} from '@/lib/types'

/** The holder's identity document: shown once given; given here, once, by those who manage wallets. */
export function WalletDocumentCard({ organization, wallet }: { organization: Organization; wallet: Wallet }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const canManage = organization.permissions.includes('wallets.manage')
  const [type, setType] = useState<DocumentType>(wallet.holder.kind === 'merchant' ? 'nit' : 'cc')
  const [number, setNumber] = useState('')
  const save = useMutation({
    mutationFn: () =>
      api<Wallet>(`/wallets/${encodeURIComponent(wallet.id)}/holder/document`, {
        method: 'PUT',
        organizationId: organization.id,
        body: { type, number },
      }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
  })
  const document = wallet.holder.document

  return (
    <Card>
      <CardHeader title={t('walletDocument.title')} description={t('walletDocument.hint')} />
      <CardBody className="flex flex-col gap-4">
        {document !== null ? (
          <DetailList
            items={[
              { label: t('walletDocument.type'), value: t(`documentTypes.${document.type}`) },
              {
                label: t('walletDocument.number'),
                value: <span className="font-mono text-xs">{document.number}</span>,
              },
            ]}
          />
        ) : (
          <p className="text-sm text-neutral-600">{t('walletDocument.none')}</p>
        )}
        {document === null && canManage && (
          <form
            className="flex flex-wrap items-end gap-3"
            onSubmit={(event) => {
              event.preventDefault()
              save.mutate()
            }}
          >
            <div className="w-56">
              <Field label={t('walletDocument.type')} htmlFor="documentType">
                <Select
                  id="documentType"
                  value={type}
                  onChange={(event) => setType(event.target.value as DocumentType)}
                >
                  {DOCUMENT_TYPES.map((code) => (
                    <option key={code} value={code}>
                      {t(`documentTypes.${code}`)}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            <div className="w-56">
              <Field
                label={t('walletDocument.number')}
                htmlFor="documentNumber"
                hint={t(`walletDocument.numberHint_${type}`)}
              >
                <Input
                  id="documentNumber"
                  value={number}
                  onChange={(event) => setNumber(event.target.value)}
                  autoComplete="off"
                />
              </Field>
            </div>
            <Button type="submit" disabled={save.isPending || number.trim() === ''}>
              {save.isPending ? t('common.saving') : t('walletDocument.save')}
            </Button>
          </form>
        )}
        {save.isError && <ErrorState of={save} />}
      </CardBody>
    </Card>
  )
}

/** The wallet's payment keys, with registering by type and cancelling for those who manage keys. */
export function WalletKeysCard({ organization, wallet }: { organization: Organization; wallet: Wallet }) {
  const { t, i18n } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const keys = useWalletKeys(organization.id, wallet.id)
  const canManage = organization.permissions.includes('keys.manage')
  const [type, setType] = useState<KeyType>('mobile')
  const [value, setValue] = useState('')
  const { keyFor, renew } = useIdempotencyKey()
  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.walletKeys(organization.id, wallet.id) })
  const needsValue = type === 'mobile' || type === 'email'
  const register = useMutation({
    mutationFn: () => {
      const body = needsValue ? { type, value } : { type }
      return api<WalletKey>(`/wallets/${encodeURIComponent(wallet.id)}/payment-keys`, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
        body,
      })
    },
    onSuccess: () => {
      renew()
      setValue('')
    },
    onSettled: refresh,
  })
  const cancel = useMutation({
    mutationFn: (key: WalletKey) =>
      api<WalletKey>(`/wallets/${encodeURIComponent(wallet.id)}/payment-keys/${encodeURIComponent(key.id)}/cancel`, {
        method: 'POST',
        organizationId: organization.id,
      }),
    onSettled: refresh,
  })
  const takesKeys = wallet.status === 'active' && wallet.currency === 'COP'
  const items = keys.data?.items ?? []

  return (
    <Card>
      <CardHeader title={t('walletKeys.title')} description={t('walletKeys.hint')} />
      <CardBody className="flex flex-col gap-4">
        {keys.isPending && <LoadingState />}
        {keys.isError && <ErrorState of={keys} />}
        {keys.isSuccess && items.length === 0 && <p className="text-sm text-neutral-600">{t('walletKeys.none')}</p>}
        {items.length > 0 && (
          <ul className="divide-y divide-neutral-100 text-sm">
            {items.map((key) => (
              <li key={key.id} className="flex flex-wrap items-center justify-between gap-3 py-2">
                <div className="min-w-0">
                  <div className="font-medium text-neutral-900">{t(`keyTypes.${key.type}`)}</div>
                  <div className="font-mono text-xs break-all text-neutral-700">{key.value}</div>
                  <div className="text-xs text-neutral-500">
                    {t('walletKeys.since', { date: formatDateTime(key.activatedAt ?? key.createdAt, i18n.language) })}
                    {key.refusal !== null && ` · ${t(`walletKeys.refusals.${key.refusal}`)}`}
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <KeyStatusBadge status={key.status} />
                  {canManage && (key.status === 'active' || key.status === 'cancelling') && (
                    <Button
                      variant="ghost"
                      size="sm"
                      disabled={cancel.isPending}
                      onClick={handler(async () => {
                        if (await confirm(t('walletKeys.cancelConfirm', { value: key.value }))) {
                          cancel.mutate(key)
                        }
                      })}
                    >
                      {t('walletKeys.cancel')}
                    </Button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
        {cancel.isError && <ErrorState of={cancel} />}
        {canManage && takesKeys && (
          <form
            className="flex flex-wrap items-end gap-3 border-t border-neutral-100 pt-4"
            onSubmit={(event) => {
              event.preventDefault()
              register.mutate()
            }}
          >
            <div className="w-48">
              <Field label={t('walletKeys.type')} htmlFor="keyType">
                <Select id="keyType" value={type} onChange={(event) => setType(event.target.value as KeyType)}>
                  {KEY_TYPES.map((code) => (
                    <option key={code} value={code}>
                      {t(`keyTypes.${code}`)}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            {needsValue ? (
              <div className="min-w-56 flex-1">
                <Field label={t('walletKeys.value')} htmlFor="keyValue" hint={t(`walletKeys.valueHint_${type}`)}>
                  <Input
                    id="keyValue"
                    value={value}
                    inputMode={type === 'mobile' ? 'tel' : 'email'}
                    autoComplete="off"
                    onChange={(event) => setValue(event.target.value)}
                  />
                </Field>
              </div>
            ) : (
              <p className="min-w-56 flex-1 pb-2 text-xs text-neutral-500">{t(`walletKeys.assigned_${type}`)}</p>
            )}
            <Button type="submit" disabled={register.isPending || (needsValue && value.trim() === '')}>
              {register.isPending ? t('walletKeys.registering') : t('walletKeys.register')}
            </Button>
          </form>
        )}
        {register.isError && <ErrorState of={register} />}
        {canManage && !takesKeys && <p className="text-xs text-neutral-500">{t('walletKeys.notEligible')}</p>}
      </CardBody>
    </Card>
  )
}

/** QR codes of one of the wallet's active keys: static, or dynamic with an amount and a reference. */
export function WalletQrCard({ organization, wallet }: { organization: Organization; wallet: Wallet }) {
  const { t, i18n } = useTranslation()
  const keys = useWalletKeys(organization.id, wallet.id)
  const currencies = useCurrencies(organization.id)
  const active = (keys.data?.items ?? []).filter((key) => key.status === 'active')
  const [keyId, setKeyId] = useState('')
  const [amountText, setAmountText] = useState('')
  const [reference, setReference] = useState('')
  const [request, setRequest] = useState<{ keyId: string; amount: number | null; reference: string } | null>(null)
  const minorUnits = minorUnitsOf(currencies.data?.items, 'COP')
  const chosen = keyId !== '' ? keyId : (active[0]?.id ?? '')
  const amount = amountText.trim() === '' ? null : parseAmount(amountText, minorUnits)
  const code = useQuery({
    queryKey: [...queryKeys.walletKeys(organization.id, wallet.id), 'qr', request] as const,
    queryFn: () => {
      const params = new URLSearchParams()
      if (request?.amount != null) {
        params.set('amount', String(request.amount))
        if (request.reference.trim() !== '') params.set('reference', request.reference.trim())
      }
      return api<QrCode>(
        `/wallets/${encodeURIComponent(wallet.id)}/payment-keys/${encodeURIComponent(request?.keyId ?? '')}/qr-code?${params.toString()}`,
        { organizationId: organization.id },
      )
    },
    enabled: request !== null,
    staleTime: Infinity,
  })

  return (
    <Card>
      <CardHeader title={t('walletQr.title')} description={t('walletQr.hint')} />
      <CardBody className="flex flex-col gap-4">
        <Alert>{t('walletQr.simulatedOnly')}</Alert>
        {active.length === 0 ? (
          <p className="text-sm text-neutral-600">{t('walletQr.noKey')}</p>
        ) : (
          <form
            className="flex flex-wrap items-end gap-3"
            onSubmit={(event) => {
              event.preventDefault()
              // Amounts in a query key travel as JSON numbers: a BigInt cannot be hashed.
              setRequest({ keyId: chosen, amount: amount === null ? null : toJsonAmount(amount), reference })
            }}
          >
            <div className="w-64">
              <Field label={t('walletQr.key')} htmlFor="qrKey">
                <Select id="qrKey" value={chosen} onChange={(event) => setKeyId(event.target.value)}>
                  {active.map((key) => (
                    <option key={key.id} value={key.id}>
                      {t('walletQr.keyOption', { type: t(`keyTypes.${key.type}`), value: key.value })}
                    </option>
                  ))}
                </Select>
              </Field>
            </div>
            <div className="w-40">
              <Field label={t('walletQr.amount')} htmlFor="qrAmount" hint={t('walletQr.amountHint')}>
                <Input
                  id="qrAmount"
                  value={amountText}
                  inputMode="decimal"
                  onChange={(event) => setAmountText(event.target.value)}
                />
              </Field>
            </div>
            <div className="w-48">
              <Field label={t('walletQr.reference')} htmlFor="qrReference" hint={t('walletQr.referenceHint')}>
                <Input
                  id="qrReference"
                  value={reference}
                  maxLength={25}
                  disabled={amountText.trim() === ''}
                  onChange={(event) => setReference(event.target.value)}
                />
              </Field>
            </div>
            <Button type="submit" disabled={amountText.trim() !== '' && amount === null}>
              {amountText.trim() === '' ? t('walletQr.generateStatic') : t('walletQr.generateDynamic')}
            </Button>
          </form>
        )}
        {amountText.trim() !== '' && amount === null && (
          <p className="text-xs text-red-700">{t('walletQr.amountInvalid')}</p>
        )}
        {code.isError && <ErrorState of={code} />}
        {code.data !== undefined && (
          <div className="flex flex-wrap items-start gap-6">
            <QrImage
              content={code.data.content}
              label={t('walletQr.imageLabel')}
              className="size-48 rounded-md border border-neutral-200"
            />
            <div className="min-w-0 flex-1">
              <DetailList
                items={[
                  { label: t('walletQr.kind'), value: t(`walletQr.kinds.${code.data.kind}`) },
                  {
                    label: t('walletQr.key'),
                    value: t('walletQr.keyOption', {
                      type: t(`keyTypes.${code.data.keyType}`),
                      value: code.data.keyValue,
                    }),
                  },
                  ...(code.data.amount === null
                    ? []
                    : [
                        {
                          label: t('walletQr.amount'),
                          value: formatMoney(t, i18n.language, code.data.amount, code.data.currency, minorUnits),
                        },
                      ]),
                  ...(code.data.reference === null
                    ? []
                    : [{ label: t('walletQr.reference'), value: code.data.reference }]),
                  {
                    label: t('walletQr.merchant'),
                    value: t('walletQr.merchantValue', { name: code.data.merchantName, city: code.data.merchantCity }),
                  },
                ]}
              />
              <div className="mt-3 text-xs text-neutral-500">{t('walletQr.content')}</div>
              <pre className="mt-1 overflow-x-auto rounded-md bg-neutral-50 p-2 font-mono text-xs break-all whitespace-pre-wrap text-neutral-800">
                {code.data.content}
              </pre>
            </div>
          </div>
        )}
      </CardBody>
    </Card>
  )
}
