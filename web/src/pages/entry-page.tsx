import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Undo2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Actor } from '@/components/actor'
import { DateTime } from '@/components/date-time'
import { DetailList } from '@/components/detail-list'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { Identifier } from '@/components/identifier'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { BalanceChecks, TAccountGrid } from '@/components/t-account'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { DataTable } from '@/components/ui/data-table'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { lineAccountName } from '@/lib/accounts'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { originLink } from '@/lib/origins'
import { queryKeys, useEntry } from '@/lib/queries'
import { systemText } from '@/lib/system-texts'
import type { Entry, Organization } from '@/lib/types'

/**
 * One journal entry, as a table of its lines or in T accounts (ADR 118): one T per account it touches, debits on the
 * left and credits on the right, with the check that debits equal credits in each currency. It links to the operation it
 * comes from, to its reversal and to the seal that holds it. Only an entry the API reverses by hand offers the action;
 * one an operation recorded says that only its operation undoes it.
 */
export function EntryPage() {
  const { entryId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <EntryDetail key={`${active.id}/${entryId}`} organization={active} entryId={entryId} />
}

function EntryDetail({ organization, entryId }: { organization: Organization; entryId: string }) {
  const { t, i18n } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const confirm = useConfirm()
  const entry = useEntry(organization.id, entryId)
  const canRecord = organization.permissions.includes('entries.record')
  const idempotency = useIdempotencyKey()
  const [view, setView] = useState<'table' | 't'>('table')

  const reverse = useMutation({
    mutationFn: () =>
      api<Entry>(`/entries/${encodeURIComponent(entryId)}/reverse`, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: idempotency.keyFor({ reverse: entryId }),
      }),
    onSuccess: async (reversal) => {
      idempotency.renew()
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.entries(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.accounts(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.wallets(organization.id) }),
      ])
      void navigate(`/entries/${reversal.id}`)
    },
  })

  const back = (
    <Link to="/entries" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('entry.back')}
    </Link>
  )

  if (entry.isPending) {
    return <LoadingState />
  }
  if (entry.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={entry} />
      </div>
    )
  }

  const data = entry.data
  const reversible = canRecord && data.reversible
  const operationOnly =
    !data.reversible &&
    data.reversedBy === null &&
    data.reverses === null &&
    (data.kind === 'incoming_payment' ||
      data.kind === 'payment_return' ||
      data.kind === 'hold_capture' ||
      data.kind === 'reconciliation_adjustment')
  const operation = data.origin === null ? null : originLink(data.origin)

  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={systemText(t, data.description)}
          description={t('entry.subtitle', { date: formatDateTime(data.recordedAt, i18n.language) })}
        />
        <div className="flex flex-wrap items-center gap-3">
          <EntryKindBadge kind={data.kind} />
          {reversible && (
            <Button
              variant="secondary"
              disabled={reverse.isPending}
              onClick={handler(async () => {
                if (
                  await confirm({
                    title: t('entry.reverseTitle'),
                    body: t('entry.reverseConfirm', { description: systemText(t, data.description) }),
                    confirmLabel: t('entry.reverse'),
                    tone: 'danger',
                  })
                ) {
                  reverse.mutate()
                }
              })}
            >
              <Undo2 className="size-4" aria-hidden />
              {reverse.isPending ? t('entry.reversing') : t('entry.reverse')}
            </Button>
          )}
        </div>
      </div>
      {reverse.isError && (
        <div className="mt-4">
          <ErrorState of={reverse} />
        </div>
      )}
      <div className="mt-4 flex flex-col gap-2">
        {data.origin !== null && (
          <Alert>
            {t(`entry.originNotes.${data.origin.type}`, { defaultValue: t('entry.originNotes.other') })}{' '}
            {operation !== null && (
              <Link to={operation} className="font-medium underline">
                {t('entry.openOperation')}
              </Link>
            )}
          </Alert>
        )}
        {operationOnly && <Alert>{t('entry.operationNote')}</Alert>}
        {data.reverses !== null && (
          <Alert>
            {t('entry.reversesNote')}{' '}
            <Link to={`/entries/${data.reverses}`} className="font-medium underline">
              {t('entry.openOriginal')}
            </Link>
          </Alert>
        )}
        {data.reversedBy !== null && (
          <Alert>
            {t('entry.reversedNote')}{' '}
            <Link to={`/entries/${data.reversedBy}`} className="font-medium underline">
              {t('entry.openReversal')}
            </Link>
          </Alert>
        )}
      </div>
      <div className="mt-8 flex flex-col gap-6">
        <Card>
          <CardHeader
            title={t('entry.lines')}
            description={view === 'table' ? t('entry.linesHint') : t('entry.tHint')}
          />
          <CardBody className="flex flex-col gap-4">
            <fieldset className="flex flex-wrap items-center gap-2">
              <legend className="sr-only">{t('entry.view')}</legend>
              {(['table', 't'] as const).map((option) => (
                <label
                  key={option}
                  className={cn(
                    'cursor-pointer rounded-md border px-3 py-1.5 text-sm focus-within:outline-2 focus-within:outline-accent-600',
                    option === view
                      ? 'border-accent-600 bg-accent-50 font-medium text-accent-700'
                      : 'border-neutral-300 bg-white',
                  )}
                >
                  <input
                    type="radio"
                    name="entry-view"
                    value={option}
                    checked={option === view}
                    onChange={() => setView(option)}
                    className="sr-only"
                  />
                  {t(`entry.views.${option}`)}
                </label>
              ))}
            </fieldset>
            {view === 't' && (
              <>
                <TAccountGrid organization={organization} accounts={data.tAccounts} />
                <BalanceChecks organization={organization} checks={data.checks} />
              </>
            )}
          </CardBody>
          {view === 'table' && (
            <DataTable label={t('entry.lines')}>
              <thead className="border-y border-neutral-200 text-xs text-neutral-600">
                <tr>
                  <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                    {t('entry.columns.number')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('entry.columns.account')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('entry.columns.debit')}
                  </th>
                  <th scope="col" className="py-2 pr-6 text-right font-medium">
                    {t('entry.columns.credit')}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {data.lines.map((line) => (
                  <tr key={line.number}>
                    <td className="py-2.5 pr-4 pl-6 text-neutral-600">{line.number}</td>
                    <td className="py-2.5 pr-4">
                      <Link to={`/accounts/${line.account.id}`} className="hover:underline">
                        <span className="mr-2 font-mono text-xs">{line.account.code}</span>
                        {lineAccountName(t, line.account)}
                      </Link>
                    </td>
                    <td className="py-2.5 pr-4 text-right">
                      {line.side === 'debit' && (
                        <Money organizationId={organization.id} amount={line.amount} currency={line.currency} />
                      )}
                    </td>
                    <td className="py-2.5 pr-6 text-right">
                      {line.side === 'credit' && (
                        <Money organizationId={organization.id} amount={line.amount} currency={line.currency} />
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
              <tfoot className="border-t border-neutral-200 font-medium">
                {data.checks.map((check) => (
                  <tr key={check.currency}>
                    <td className="py-2.5 pr-4 pl-6" />
                    <th scope="row" className="py-2.5 pr-4 text-left">
                      {t('entry.totalIn', { currency: check.currency })}
                    </th>
                    <td className="py-2.5 pr-4 text-right">
                      <Money organizationId={organization.id} amount={check.debits} currency={check.currency} />
                    </td>
                    <td className="py-2.5 pr-6 text-right">
                      <Money organizationId={organization.id} amount={check.credits} currency={check.currency} />
                    </td>
                  </tr>
                ))}
              </tfoot>
            </DataTable>
          )}
        </Card>
        <Card>
          <CardHeader title={t('entry.details')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('entry.kind'), value: <EntryKindBadge kind={data.kind} /> },
                { label: t('entry.recordedAt'), value: <DateTime value={data.recordedAt} /> },
                { label: t('entry.recordedBy'), value: <Actor organization={organization} id={data.recordedBy} /> },
                {
                  label: t('entry.seal'),
                  value:
                    data.sealNumber === null ? (
                      t('entry.notSealed')
                    ) : organization.permissions.includes('seals.view') ? (
                      <Link to={`/seals/${data.sealNumber}`} className="text-accent-700 hover:underline">
                        {t('entry.sealNumber', { number: data.sealNumber })}
                      </Link>
                    ) : (
                      t('entry.sealNumber', { number: data.sealNumber })
                    ),
                },
                { label: t('entry.identifier'), value: <Identifier value={data.id} /> },
              ]}
            />
          </CardBody>
        </Card>
      </div>
    </div>
  )
}
