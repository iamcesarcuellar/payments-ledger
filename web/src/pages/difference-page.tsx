import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, Navigate, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { EntryKindBadge } from '@/components/entry-kind-badge'
import { OperationTrail } from '@/components/operation-trail'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Textarea } from '@/components/ui/input'
import { actorName } from '@/lib/actors'
import { api } from '@/lib/api'
import { formatDate, formatDateTime } from '@/lib/format'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { accountName } from '@/lib/accounts'
import { queryKeys, useAccounts, useDifference, useMe, useMembers, useAdjustment } from '@/lib/queries'
import { differenceState, differenceStateTone, fileName, railDay } from '@/lib/reconciliation'
import type { DifferenceDetail, Member, Organization, Adjustment } from '@/lib/types'

/**
 * One difference: its type, its amount and where it stands; its two sides next to each other (the line of the settlement
 * file and the lines of the rail clearing account that formed it); the adjusting entry it would record, which the
 * difference fixes; the actions each member's permissions allow (propose; approve or reject another member's proposal;
 * withdraw one's own); its adjustments and its history.
 */
export function DifferencePage() {
  const { differenceId = '' } = useParams()
  const { active } = useActiveOrganization()
  const me = useMe()
  if (active === undefined) {
    return <NoOrganization />
  }
  return (
    <Difference
      key={`${active.id}/${differenceId}`}
      organization={active}
      differenceId={differenceId}
      userId={me.data?.user.id ?? ''}
    />
  )
}

/** An adjusting entry names its adjustment as its origin: this opens the difference it resolved. */
export function AdjustmentRedirect() {
  const { adjustmentId = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <AdjustmentTarget organization={active} adjustmentId={adjustmentId} />
}

function AdjustmentTarget({ organization, adjustmentId }: { organization: Organization; adjustmentId: string }) {
  const adjustment = useAdjustment(organization.id, adjustmentId)
  if (adjustment.isPending) {
    return <LoadingState />
  }
  if (adjustment.isError) {
    return <ErrorState of={adjustment} />
  }
  return <Navigate to={`/reconciliation/differences/${adjustment.data.differenceId}`} replace />
}

function Difference({
  organization,
  differenceId,
  userId,
}: {
  organization: Organization
  differenceId: string
  userId: string
}) {
  const { t, i18n } = useTranslation()
  const detail = useDifference(organization.id, differenceId)
  const members = useMembers(organization.id)
  // The planned entry names its accounts as the chart does: a system account by its purpose, in the reader's language.
  const chart = useAccounts(organization.id)
  const accountOf = (account: { id: string; code: string; name: string }) => {
    const known = chart.data?.items.find((one) => one.id === account.id)
    return `${account.code} · ${known === undefined ? account.name : accountName(t, known)}`
  }
  const back = (
    <Link to="/reconciliation" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('reconciliation.difference.back')}
    </Link>
  )
  if (detail.isPending) {
    return <LoadingState />
  }
  if (detail.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={detail} />
      </div>
    )
  }
  const data = detail.data
  const { difference } = data
  const pending = data.adjustments.find((adjustment) => adjustment.status === 'pending')
  const money = (amount: number, className?: string) => (
    <Money organizationId={organization.id} amount={amount} currency="COP" className={className} />
  )
  return (
    <div>
      {back}
      <div className="mt-4 flex flex-wrap items-start justify-between gap-4">
        <PageHeader
          title={t(`reconciliation.differenceTypes.${difference.type}`)}
          description={t(`reconciliation.differenceTypeNotes.${difference.type}`)}
        />
        <Badge className={differenceStateTone(difference)}>
          {differenceState(t, difference, pending !== undefined)}
        </Badge>
      </div>
      <div className="mt-8 grid gap-6 md:grid-cols-3">
        <Card className="md:col-span-1">
          <CardHeader title={t('reconciliation.difference.summary')} />
          <CardBody>
            <DetailList
              items={[
                { label: t('reconciliation.difference.amount'), value: money(difference.amount, 'font-semibold') },
                {
                  label: t('reconciliation.difference.direction'),
                  value: t(
                    difference.amount > 0
                      ? 'reconciliation.difference.railSaysMore'
                      : 'reconciliation.difference.railSaysLess',
                  ),
                },
                {
                  label: t('reconciliation.difference.reference'),
                  value: (
                    <span className="font-mono text-xs break-all">
                      {difference.reference ?? t('reconciliation.differences.noReference')}
                    </span>
                  ),
                },
                {
                  label: t('reconciliation.difference.file'),
                  value:
                    data.file === null ? (
                      ''
                    ) : (
                      <Link
                        to={`/reconciliation/settlement-files/${data.file.id}`}
                        className="text-accent-700 hover:underline"
                      >
                        {fileName(t, data.file.sequence)}
                        {data.file.settlementDate === null
                          ? ''
                          : ` · ${formatDate(railDay(data.file.settlementDate), i18n.language)}`}
                      </Link>
                    ),
                },
                { label: t('reconciliation.difference.foundAsOf'), value: <DateTime value={difference.dueAt} /> },
                ...(data.undoes === null
                  ? []
                  : [
                      {
                        label: t('reconciliation.difference.undoes'),
                        value: (
                          <Link
                            to={`/reconciliation/differences/${data.undoes.id}`}
                            className="text-accent-700 hover:underline"
                          >
                            {t(`reconciliation.differenceTypes.${data.undoes.type}`)}
                          </Link>
                        ),
                      },
                    ]),
              ]}
            />
          </CardBody>
        </Card>
        <Card className="md:col-span-2">
          <CardHeader
            title={t('reconciliation.difference.sides')}
            description={t('reconciliation.difference.sidesHint')}
          />
          <CardBody className="grid gap-6 sm:grid-cols-2">
            <div>
              <h3 className="text-sm font-medium text-neutral-900">{t('reconciliation.difference.fileSide')}</h3>
              {data.fileLine === null ? (
                <p className="mt-2 text-sm text-neutral-600">{t('reconciliation.difference.noFileLine')}</p>
              ) : (
                <dl className="mt-2 grid grid-cols-[auto_minmax(0,1fr)] gap-x-4 gap-y-1.5 text-sm">
                  <dt className="text-neutral-500">{t('reconciliation.difference.line')}</dt>
                  <dd>{data.fileLine.lineNo}</dd>
                  <dt className="text-neutral-500">{t('reconciliation.difference.kind')}</dt>
                  <dd>{t(`reconciliation.lineKinds.${data.fileLine.kind}`)}</dd>
                  <dt className="text-neutral-500">{t('reconciliation.difference.lineAmount')}</dt>
                  <dd>{money(data.fileLine.direction === 'credit' ? data.fileLine.amount : -data.fileLine.amount)}</dd>
                  <dt className="text-neutral-500">{t('reconciliation.difference.settled')}</dt>
                  <dd>{formatDate(railDay(data.fileLine.settlementDate), i18n.language)}</dd>
                  {data.fileLine.endToEndId !== null && (
                    <>
                      <dt className="text-neutral-500">{t('reconciliation.difference.endToEnd')}</dt>
                      <dd className="font-mono text-xs break-all">{data.fileLine.endToEndId}</dd>
                    </>
                  )}
                </dl>
              )}
            </div>
            <div>
              <h3 className="text-sm font-medium text-neutral-900">{t('reconciliation.difference.ledgerSide')}</h3>
              {data.ledgerLines.length === 0 ? (
                <p className="mt-2 text-sm text-neutral-600">{t('reconciliation.difference.noLedgerLines')}</p>
              ) : (
                <ul className="mt-2 flex flex-col gap-2 text-sm">
                  {data.ledgerLines.map((line) => (
                    <li
                      key={`${line.entryId}/${line.lineNo}`}
                      className="rounded-md border border-neutral-200 px-3 py-2"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <EntryKindBadge kind={line.entryKind} />
                        {money(line.side === 'debit' ? line.amount : -line.amount)}
                      </div>
                      <div className="mt-1 text-xs text-neutral-600">
                        {t(`sides.${line.side}`)} · {formatDateTime(line.recordedAt, i18n.language)} ·{' '}
                        <Link to={`/entries/${line.entryId}`} className="text-accent-700 hover:underline">
                          {t('reconciliation.difference.openEntry')}
                        </Link>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </CardBody>
        </Card>
      </div>
      <Card className="mt-6">
        <CardHeader
          title={t('reconciliation.difference.entry')}
          description={t('reconciliation.difference.entryHint')}
        />
        <CardBody>
          <DataTable label={t('reconciliation.difference.entry')}>
            <thead className="text-xs text-neutral-500">
              <tr>
                <th scope="col" className="py-1 pr-4 font-medium">
                  {t('reconciliation.difference.account')}
                </th>
                <th scope="col" className="py-1 pr-4 text-right font-medium">
                  {t('sides.debit')}
                </th>
                <th scope="col" className="py-1 text-right font-medium">
                  {t('sides.credit')}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td className="py-1.5 pr-4">{data.entry.debit === null ? '' : accountOf(data.entry.debit)}</td>
                <td className="py-1.5 pr-4 text-right">{money(data.entry.amount)}</td>
                <td className="py-1.5 text-right" />
              </tr>
              <tr>
                <td className="py-1.5 pr-4">{data.entry.credit === null ? '' : accountOf(data.entry.credit)}</td>
                <td className="py-1.5 pr-4 text-right" />
                <td className="py-1.5 text-right">{money(data.entry.amount)}</td>
              </tr>
            </tbody>
          </DataTable>
        </CardBody>
      </Card>
      <Actions
        organization={organization}
        detail={data}
        pending={pending}
        userId={userId}
        members={members.data?.items}
      />
      <Card className="mt-6">
        <CardHeader title={t('reconciliation.difference.adjustments')} />
        <CardBody>
          {data.adjustments.length === 0 ? (
            <p className="text-sm text-neutral-600">{t('reconciliation.difference.noAdjustments')}</p>
          ) : (
            <ul className="divide-y divide-neutral-100 text-sm">
              {data.adjustments.map((adjustment) => (
                <AdjustmentItem key={adjustment.id} adjustment={adjustment} members={members.data?.items} />
              ))}
            </ul>
          )}
        </CardBody>
      </Card>
      {data.adjustments.some((adjustment) => adjustment.status === 'approved') && (
        <div className="mt-6">
          <OperationTrail
            organization={organization}
            origins={data.adjustments
              .filter((adjustment) => adjustment.status === 'approved')
              .map((adjustment) => `reconciliation_resolution:${adjustment.id}`)}
          />
        </div>
      )}
      <Card className="mt-6">
        <CardHeader title={t('reconciliation.difference.history')} />
        <CardBody>
          <ol className="flex flex-col gap-2 text-sm">
            {data.history.map((item, index) => (
              <li key={`${item.at}/${index}`} className="flex flex-wrap items-baseline justify-between gap-3">
                <span>
                  {t(`reconciliation.historyEvents.${item.what}`, {
                    actor: actorName(t, members.data?.items, item.actor),
                    detail:
                      item.detail === null
                        ? ''
                        : t(`reconciliation.historyDetails.${item.detail}`, { defaultValue: item.detail }),
                  })}
                </span>
                <span className="text-xs text-neutral-500">
                  <DateTime value={item.at} />
                </span>
              </li>
            ))}
          </ol>
        </CardBody>
      </Card>
    </div>
  )
}

function AdjustmentItem({ adjustment, members }: { adjustment: Adjustment; members: readonly Member[] | undefined }) {
  const { t } = useTranslation()
  return (
    <li className="flex flex-col gap-1 py-2.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Badge>{t(`reconciliation.adjustmentStatuses.${adjustment.status}`)}</Badge>
        <span className="text-xs text-neutral-500">
          <DateTime value={adjustment.proposedAt} />
        </span>
      </div>
      <p className="text-neutral-800">
        {t('reconciliation.difference.proposedBy', { name: actorName(t, members, adjustment.proposedBy) })}:{' '}
        {adjustment.proposalNote}
      </p>
      {adjustment.decidedBy !== null && adjustment.status !== 'pending' && (
        <p className="text-neutral-700">
          {t(`reconciliation.difference.decidedBy.${adjustment.status}`, {
            name: actorName(t, members, adjustment.decidedBy),
            reason:
              adjustment.cancelReason === null ? '' : t(`reconciliation.cancelReasons.${adjustment.cancelReason}`),
          })}
          {adjustment.decisionNote === null ? '' : `: ${adjustment.decisionNote}`}
        </p>
      )}
      {adjustment.entryId !== null && (
        <Link to={`/entries/${adjustment.entryId}`} className="text-xs text-accent-700 hover:underline">
          {t('reconciliation.difference.openAdjustment')}
        </Link>
      )}
    </li>
  )
}

/**
 * What the member may do now: propose while the difference is open and has no pending proposal (with the permission to
 * resolve); approve or reject another member's pending proposal (with the permission to approve, never one's own); or
 * withdraw one's own. Each action keeps its Idempotency-Key across retries.
 */
function Actions({
  organization,
  detail,
  pending,
  userId,
  members,
}: {
  organization: Organization
  detail: DifferenceDetail
  pending: Adjustment | undefined
  userId: string
  members: readonly Member[] | undefined
}) {
  const { t } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const [note, setNote] = useState('')
  const { keyFor, renew } = useIdempotencyKey()
  const canResolve = organization.permissions.includes('reconciliation.resolve')
  const canApprove = organization.permissions.includes('reconciliation.approve')
  const open = detail.difference.status === 'open'
  const own = pending !== undefined && pending.proposedBy === userId
  const act = useMutation({
    mutationFn: (action: 'propose' | 'approve' | 'reject' | 'withdraw') => {
      const body =
        action === 'withdraw'
          ? {}
          : action === 'approve'
            ? { note: note.trim() === '' ? null : note.trim() }
            : { note: note.trim() }
      const path =
        action === 'propose'
          ? `/reconciliation/differences/${encodeURIComponent(detail.difference.id)}/adjustments`
          : `/reconciliation/adjustments/${encodeURIComponent(pending?.id ?? '')}/${action}`
      return api<Adjustment>(path, {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor({ action, path, body }),
        body,
      })
    },
    onSuccess: () => {
      setNote('')
      renew()
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.reconciliation(organization.id) }),
  })
  const mayPropose = open && pending === undefined && canResolve
  const mayDecide = open && pending !== undefined && canApprove && !own
  const mayWithdraw = open && pending !== undefined && own && canResolve
  if (!mayPropose && !mayDecide && !mayWithdraw) {
    if (open && pending !== undefined && own && canApprove) {
      return (
        <div className="mt-6">
          <Alert>{t('reconciliation.actions.ownProposal')}</Alert>
        </div>
      )
    }
    return null
  }
  return (
    <Card className="mt-6">
      <CardHeader
        title={mayPropose ? t('reconciliation.actions.proposeTitle') : t('reconciliation.actions.decideTitle')}
        description={
          mayPropose
            ? t('reconciliation.actions.proposeHint')
            : t('reconciliation.actions.decideHint', { name: actorName(t, members, pending?.proposedBy ?? '') })
        }
      />
      <CardBody className="flex flex-col gap-4">
        {pending !== undefined && (
          <p className="text-sm text-neutral-700">
            {t('reconciliation.difference.proposedBy', { name: actorName(t, members, pending.proposedBy) })}:{' '}
            {pending.proposalNote}
          </p>
        )}
        {(mayPropose || mayDecide) && (
          <Field
            label={mayPropose ? t('reconciliation.actions.note') : t('reconciliation.actions.decisionNote')}
            htmlFor="adjustmentNote"
            hint={mayPropose ? t('reconciliation.actions.noteHint') : t('reconciliation.actions.decisionNoteHint')}
          >
            <Textarea
              id="adjustmentNote"
              rows={3}
              maxLength={500}
              value={note}
              onChange={(event) => setNote(event.target.value)}
            />
          </Field>
        )}
        <div className="flex flex-wrap gap-3">
          {mayPropose && (
            <Button disabled={act.isPending || note.trim() === ''} onClick={() => act.mutate('propose')}>
              {t('reconciliation.actions.propose')}
            </Button>
          )}
          {mayDecide && (
            <>
              <Button
                disabled={act.isPending}
                onClick={handler(async () => {
                  if (await confirm(t('reconciliation.actions.approveConfirm'))) {
                    act.mutate('approve')
                  }
                })}
              >
                {t('reconciliation.actions.approve')}
              </Button>
              <Button
                variant="danger"
                disabled={act.isPending || note.trim() === ''}
                onClick={() => act.mutate('reject')}
              >
                {t('reconciliation.actions.reject')}
              </Button>
            </>
          )}
          {mayWithdraw && (
            <Button variant="secondary" disabled={act.isPending} onClick={() => act.mutate('withdraw')}>
              {t('reconciliation.actions.withdraw')}
            </Button>
          )}
        </div>
        {act.isError && <ErrorState of={act} />}
      </CardBody>
    </Card>
  )
}
