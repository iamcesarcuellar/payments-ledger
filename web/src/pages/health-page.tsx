import { useMutation, useQueryClient } from '@tanstack/react-query'
import { CheckCircle2, CircleAlert, CircleHelp, Clock, Play, XCircle } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useActiveOrganization } from '@/app/active-organization'
import { DateTime } from '@/components/date-time'
import { Identifier } from '@/components/identifier'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { DataTable } from '@/components/ui/data-table'
import { EmptyState, ErrorState, ForbiddenState, LoadingState } from '@/components/ui/states'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { queryKeys, useHealth, useInvariants } from '@/lib/queries'
import type { Health, HealthState, InvariantRule, InvariantStatus, Invariants, Organization } from '@/lib/types'

/**
 * The system's health (ADR 116) and the organization's invariants (ADR 115). The invariants are the active organization's
 * own: checks the product makes on its own data, which detect an inconsistency and neither prevent nor repair it. The rest
 * are figures of the whole system, counts and ages over every organization, never one organization's data; each says
 * when it was measured, and an old measurement is shown as old.
 */
export function HealthPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <HealthView key={active.id} organization={active} />
}

function HealthView({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const canSystem = organization.permissions.includes('events.view')
  const canInvariants = organization.permissions.includes('invariants.view')
  const health = useHealth(organization.id, canSystem)
  const invariants = useInvariants(organization.id, canInvariants)
  return (
    <div className="flex flex-col gap-8">
      <PageHeader title={t('health.title')} description={t('health.description')} />
      <section aria-labelledby="health-invariants" className="flex flex-col gap-4">
        <h2 id="health-invariants" className="text-lg font-semibold text-neutral-900">
          {t('health.invariants.title')}
        </h2>
        <p className="max-w-prose text-sm text-neutral-600">{t('health.invariants.scope')}</p>
        {!canInvariants ? (
          <ForbiddenState />
        ) : (
          <>
            {invariants.isPending && <LoadingState />}
            {invariants.isError && <ErrorState of={invariants} />}
            {invariants.data !== undefined && (
              <InvariantsView organization={organization} invariants={invariants.data} />
            )}
          </>
        )}
      </section>
      <section aria-labelledby="health-system" className="flex flex-col gap-4">
        <h2 id="health-system" className="text-lg font-semibold text-neutral-900">
          {t('health.system.title')}
        </h2>
        <p className="max-w-prose text-sm text-neutral-600">{t('health.system.scope')}</p>
        {!canSystem ? (
          <ForbiddenState />
        ) : (
          <>
            {health.isPending && <LoadingState />}
            {health.isError && <ErrorState of={health} />}
            {health.data !== undefined && <SystemView health={health.data} />}
          </>
        )}
      </section>
    </div>
  )
}

export function HealthBadge({ state }: { state: HealthState }) {
  const { t } = useTranslation()
  const Icon = state === 'ok' ? CheckCircle2 : state === 'attention' ? CircleAlert : XCircle
  return (
    <Badge
      className={cn(
        'gap-1',
        state === 'ok' && 'border-emerald-200 bg-emerald-50 text-emerald-800',
        state === 'attention' && 'border-amber-200 bg-amber-50 text-amber-900',
        state === 'bad' && 'border-red-200 bg-red-50 text-red-800',
      )}
    >
      <Icon className="size-3.5" aria-hidden />
      {t(`health.states.${state}`)}
    </Badge>
  )
}

function RuleBadge({ status }: { status: InvariantStatus }) {
  const { t } = useTranslation()
  const Icon =
    status === 'holds' ? CheckCircle2 : status === 'fails' ? XCircle : status === 'not_evaluable' ? Clock : CircleHelp
  return (
    <Badge
      className={cn(
        'gap-1',
        status === 'holds' && 'border-emerald-200 bg-emerald-50 text-emerald-800',
        status === 'fails' && 'border-red-200 bg-red-50 text-red-800',
        status === 'not_evaluable' && 'border-amber-200 bg-amber-50 text-amber-900',
      )}
    >
      <Icon className="size-3.5" aria-hidden />
      {t(`invariants.statuses.${status}`)}
    </Badge>
  )
}

function Figures({ figures }: { figures: Record<string, number> }) {
  const { i18n } = useTranslation()
  const numbers = new Intl.NumberFormat(i18n.language)
  const entries = Object.entries(figures)
  if (entries.length === 0) {
    return null
  }
  return (
    <dl className="grid grid-cols-[minmax(0,auto)_minmax(0,1fr)] gap-x-3 gap-y-0.5 text-xs">
      {entries.map(([name, value]) => (
        <div key={name} className="contents">
          <dt className="font-mono break-all text-neutral-600">{name}</dt>
          <dd className="tabular-nums">{numbers.format(value)}</dd>
        </div>
      ))}
    </dl>
  )
}

function InvariantsView({ organization, invariants }: { organization: Organization; invariants: Invariants }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const canEvaluate = organization.permissions.includes('invariants.evaluate')
  const evaluate = useMutation({
    mutationFn: () => api<Invariants>('/invariants/evaluations', { method: 'POST', organizationId: organization.id }),
    onSettled: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.invariants(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.health(organization.id) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.dashboard(organization.id) }),
      ])
    },
  })
  const running = invariants.evaluation.runningSince
  return (
    <div className="flex flex-col gap-6">
      <Card>
        <CardHeader title={t('health.invariants.rules')} description={t('health.invariants.meaning')} />
        <CardBody className="flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
            <p className="text-neutral-700">
              {invariants.evaluation.finishedAt === null ? (
                t('health.invariants.never')
              ) : (
                <>
                  {t('health.invariants.lastEvaluation', {
                    trigger: t(`invariants.triggers.${invariants.evaluation.trigger ?? 'job'}`),
                  })}{' '}
                  <DateTime value={invariants.evaluation.finishedAt} />
                </>
              )}
            </p>
            {canEvaluate && (
              <Button
                variant="secondary"
                disabled={evaluate.isPending || running !== null}
                onClick={() => evaluate.mutate()}
              >
                <Play className="size-4" aria-hidden />
                {evaluate.isPending ? t('health.invariants.evaluating') : t('health.invariants.evaluate')}
              </Button>
            )}
          </div>
          {running !== null && (
            <p role="status" className="flex items-center gap-2 text-sm text-amber-900">
              <Clock className="size-4" aria-hidden />
              {t('health.invariants.running')} <DateTime value={running} />
            </p>
          )}
          {evaluate.isError && <ErrorState of={evaluate} />}
        </CardBody>
        <DataTable label={t('health.invariants.rules')}>
          <thead className="border-y border-neutral-200 text-xs text-neutral-600">
            <tr>
              <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                {t('health.invariants.columns.rule')}
              </th>
              <th scope="col" className="py-2 pr-4 font-medium">
                {t('health.invariants.columns.status')}
              </th>
              <th scope="col" className="py-2 pr-6 font-medium">
                {t('health.invariants.columns.figures')}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100 align-top">
            {invariants.rules.map((rule) => (
              <RuleRow key={rule.invariant} rule={rule} />
            ))}
          </tbody>
        </DataTable>
      </Card>
      <Card>
        <CardHeader title={t('health.invariants.failures')} description={t('health.invariants.failuresHint')} />
        {invariants.failures.length === 0 ? (
          <CardBody>
            <EmptyState>{t('health.invariants.noFailures')}</EmptyState>
          </CardBody>
        ) : (
          <DataTable label={t('health.invariants.failures')}>
            <thead className="border-b border-neutral-200 text-xs text-neutral-600">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                  {t('health.invariants.columns.rule')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('health.invariants.columns.failingSince')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('health.invariants.columns.recoveredAt')}
                </th>
                <th scope="col" className="py-2 pr-6 font-medium">
                  {t('health.invariants.columns.firstFigures')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100 align-top">
              {invariants.failures.map((failure) => (
                <tr key={failure.id}>
                  <td className="py-2.5 pr-4 pl-6">
                    <span className="font-medium">{t(`invariants.rules.${failure.invariant}`)}</span>
                    <span className="block text-xs text-neutral-600">
                      {t('health.invariants.evaluations', { count: failure.evaluations })}
                    </span>
                  </td>
                  <td className="py-2.5 pr-4 whitespace-nowrap">
                    <DateTime value={failure.failingSince} />
                  </td>
                  <td className="py-2.5 pr-4 whitespace-nowrap">
                    {failure.recoveredAt === null ? (
                      <span className="inline-flex items-center gap-1 text-red-800">
                        <XCircle className="size-3.5" aria-hidden />
                        {t('health.invariants.stillFailing')}
                      </span>
                    ) : (
                      <DateTime value={failure.recoveredAt} />
                    )}
                  </td>
                  <td className="py-2.5 pr-6">
                    <Figures figures={failure.firstFigures} />
                    {failure.examples.length > 0 && (
                      <ul className="mt-1 flex flex-col gap-0.5">
                        {failure.examples.map((example) => (
                          <li key={example} className="min-w-0">
                            <Identifier value={example} />
                          </li>
                        ))}
                      </ul>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </DataTable>
        )}
      </Card>
    </div>
  )
}

function RuleRow({ rule }: { rule: InvariantRule }) {
  const { t } = useTranslation()
  return (
    <tr>
      <td className="max-w-md py-2.5 pr-4 pl-6">
        <span className="font-medium">{t(`invariants.rules.${rule.invariant}`)}</span>
        <span className="block text-xs text-neutral-600">{t(`invariants.requirements.${rule.invariant}`)}</span>
        {rule.evaluatedAt !== null && (
          <span className="block text-xs text-neutral-600">
            <DateTime value={rule.evaluatedAt} />
          </span>
        )}
      </td>
      <td className="py-2.5 pr-4">
        <RuleBadge status={rule.status} />
        {rule.reason !== null && (
          <span className="mt-1 block max-w-xs text-xs text-amber-900">
            {rule.reason
              .split(',')
              .map((reason) => t(`invariants.reasons.${reason}`))
              .join(' ')}
          </span>
        )}
        {rule.note !== null && (
          <span className="mt-1 block max-w-xs text-xs text-neutral-600">
            {rule.note
              .split(',')
              .map((note) => t(`invariants.notes.${note}`))
              .join(' ')}
          </span>
        )}
        {rule.checkedSince !== null && (
          <span className="mt-1 block max-w-xs text-xs text-neutral-600">
            {t('invariants.checkedSince')} <DateTime value={rule.checkedSince} />
          </span>
        )}
      </td>
      <td className="py-2.5 pr-6">
        <Figures figures={rule.figures} />
        {rule.examples.length > 0 && (
          <div className="mt-1">
            <p className="text-xs text-neutral-600">{t('invariants.examples')}</p>
            <ul className="flex flex-col gap-0.5">
              {rule.examples.map((example) => (
                <li key={example} className="min-w-0">
                  <Identifier value={example} />
                </li>
              ))}
            </ul>
          </div>
        )}
      </td>
    </tr>
  )
}

function Measured({ at, stale }: { at: string | null; stale: boolean }) {
  const { t } = useTranslation()
  if (at === null) {
    return <span className="text-xs text-red-800">{t('health.neverMeasured')}</span>
  }
  return (
    <span
      className={cn(
        'inline-flex flex-wrap items-center gap-1 text-xs',
        stale ? 'font-medium text-red-800' : 'text-neutral-600',
      )}
    >
      {stale && <Clock className="size-3.5" aria-hidden />}
      {stale ? t('health.stale') : t('health.measured')} <DateTime value={at} />
    </span>
  )
}

function SystemView({ health }: { health: Health }) {
  const { t, i18n } = useTranslation()
  const numbers = new Intl.NumberFormat(i18n.language)
  const seconds = (value: number) => t('health.seconds', { value: numbers.format(Math.round(value)) })
  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-center gap-3 text-sm">
        <span className="font-medium">{t('health.overall')}</span>
        <HealthBadge state={health.state} />
        <span className="text-neutral-600">
          {t('health.checkedAt')} <DateTime value={health.checkedAt} />
        </span>
      </div>
      <p className="text-xs text-neutral-600">
        {t('health.thresholds', {
          stale: health.thresholds.staleAfterSeconds,
          outboxAttention: health.thresholds.outboxAttentionSeconds,
          outboxBad: health.thresholds.outboxBadSeconds,
          lagAttention: health.thresholds.consumerAttentionLag,
          lagBad: health.thresholds.consumerBadLag,
          jobAttention: health.thresholds.jobAttentionSeconds,
          jobBad: health.thresholds.jobBadSeconds,
        })}
      </p>
      <Card>
        <CardHeader title={t('health.outbox.title')} description={t('health.outbox.hint')} />
        <CardBody>
          <dl className="grid grid-cols-[minmax(0,auto)_minmax(0,1fr)] gap-x-6 gap-y-2 text-sm">
            <dt className="text-neutral-600">{t('health.columns.state')}</dt>
            <dd>
              <HealthBadge state={health.outbox.state} />
            </dd>
            <dt className="text-neutral-600">{t('health.outbox.pending')}</dt>
            <dd className="tabular-nums">{numbers.format(health.outbox.pending)}</dd>
            <dt className="text-neutral-600">{t('health.outbox.oldest')}</dt>
            <dd>
              {health.outbox.pending === 0 ? t('health.nothingWaits') : seconds(health.outbox.oldestPendingAgeSeconds)}
            </dd>
            <dt className="text-neutral-600">{t('health.columns.measured')}</dt>
            <dd>
              <Measured at={health.outbox.measuredAt} stale={health.outbox.stale} />
            </dd>
          </dl>
        </CardBody>
      </Card>
      <Card>
        <CardHeader title={t('health.consumers.title')} description={t('health.consumers.hint')} />
        {health.consumers.length === 0 ? (
          <CardBody>
            <EmptyState>{t('health.consumers.none')}</EmptyState>
          </CardBody>
        ) : (
          <DataTable label={t('health.consumers.title')}>
            <thead className="border-b border-neutral-200 text-xs text-neutral-600">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                  {t('health.consumers.consumer')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('health.columns.state')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('health.consumers.lag')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('health.consumers.retrying')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('health.consumers.failed')}
                </th>
                <th scope="col" className="py-2 pr-6 font-medium">
                  {t('health.columns.measured')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {health.consumers.map((consumer) => (
                <tr key={consumer.consumer}>
                  <th scope="row" className="py-2.5 pr-4 pl-6 text-left font-normal">
                    {t(`health.consumers.names.${consumer.consumer}`)}
                  </th>
                  <td className="py-2.5 pr-4">
                    <HealthBadge state={consumer.state} />
                  </td>
                  <td className="py-2.5 pr-4 text-right tabular-nums">{numbers.format(consumer.lag)}</td>
                  <td className="py-2.5 pr-4 text-right tabular-nums">{numbers.format(consumer.retrying)}</td>
                  <td className="py-2.5 pr-4 text-right tabular-nums">{numbers.format(consumer.failed)}</td>
                  <td className="py-2.5 pr-6">
                    <Measured at={consumer.measuredAt} stale={consumer.stale} />
                  </td>
                </tr>
              ))}
            </tbody>
          </DataTable>
        )}
      </Card>
      <Card>
        <CardHeader title={t('health.projections.title')} description={t('health.projections.hint')} />
        <CardBody>
          <ul className="flex flex-col gap-2 text-sm">
            {health.projections.map((projection) => (
              <li key={projection.name} className="flex flex-wrap items-center gap-3">
                <span className="font-medium">{t(`health.projections.names.${projection.name}`)}</span>
                <HealthBadge state={projection.state} />
                <span className="text-neutral-700">{t(`health.projections.statuses.${projection.status}`)}</span>
                <span className="text-neutral-600">
                  {t('health.projections.generation', { generation: projection.generation })}
                </span>
              </li>
            ))}
          </ul>
        </CardBody>
      </Card>
      <Card>
        <CardHeader title={t('health.jobs.title')} description={t('health.jobs.hint')} />
        {health.jobs.length === 0 ? (
          <CardBody>
            <EmptyState>{t('health.jobs.none')}</EmptyState>
          </CardBody>
        ) : (
          <DataTable label={t('health.jobs.title')}>
            <thead className="border-b border-neutral-200 text-xs text-neutral-600">
              <tr>
                <th scope="col" className="py-2 pr-4 pl-6 font-medium">
                  {t('health.jobs.job')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('health.columns.state')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('health.jobs.lastSucceeded')}
                </th>
                <th scope="col" className="py-2 pr-4 text-right font-medium">
                  {t('health.jobs.pending')}
                </th>
                <th scope="col" className="py-2 pr-4 font-medium">
                  {t('health.jobs.oldest')}
                </th>
                <th scope="col" className="py-2 pr-6 font-medium">
                  {t('health.columns.measured')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100 align-top">
              {health.jobs.map((job) => (
                <tr key={job.job}>
                  <th scope="row" className="py-2.5 pr-4 pl-6 text-left font-normal">
                    {t(`health.jobs.names.${job.job}`)}
                    {!job.enabled && <span className="block text-xs text-amber-900">{t('health.jobs.off')}</span>}
                    {Object.entries(job.details).map(([name, value]) => (
                      <span key={name} className="block text-xs text-neutral-600">
                        {t(`health.jobs.details.${name}`, { count: value })}
                      </span>
                    ))}
                  </th>
                  <td className="py-2.5 pr-4">
                    <HealthBadge state={job.state} />
                  </td>
                  <td className="py-2.5 pr-4 whitespace-nowrap">
                    {job.lastSucceededAt === null ? t('health.jobs.notYet') : <DateTime value={job.lastSucceededAt} />}
                    {job.lastFailedAt !== null && (
                      <span className="block text-xs text-red-800">
                        {t('health.jobs.lastFailed', { failure: job.lastFailure ?? '' })}{' '}
                        <DateTime value={job.lastFailedAt} />
                      </span>
                    )}
                  </td>
                  <td className="py-2.5 pr-4 text-right tabular-nums">{numbers.format(job.pending)}</td>
                  <td className="py-2.5 pr-4 whitespace-nowrap">
                    {job.pending === 0 ? t('health.nothingWaits') : seconds(job.oldestPendingAgeSeconds)}
                  </td>
                  <td className="py-2.5 pr-6">
                    <Measured at={job.measuredAt} stale={job.stale} />
                  </td>
                </tr>
              ))}
            </tbody>
          </DataTable>
        )}
      </Card>
    </div>
  )
}
