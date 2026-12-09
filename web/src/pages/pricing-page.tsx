import { useMutation } from '@tanstack/react-query'
import { DateTime } from '@/components/date-time'
import { DataTable } from '@/components/ui/data-table'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { ChevronDown, ChevronRight, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import {
  Checkbox,
  FeeTariffForm,
  FormActions,
  InForce,
  ReleaseDelayForm,
  TariffValue,
  VersionForm,
  VersionHistory,
} from '@/components/pricing-forms'
import { Alert } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input, Select } from '@/components/ui/input'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { formatDelay } from '@/lib/delays'
import { handler } from '@/lib/handler'
import { useIdempotencyKey } from '@/lib/idempotency'
import { useRefreshPricing } from '@/lib/pricing'
import { usePricing } from '@/lib/queries'
import { formatRate, parseRate, rateInput } from '@/lib/rates'
import {
  WITHHOLDING_TAXES,
  type FeeTariff,
  type History,
  type Organization,
  type Pricing,
  type ReleaseDelay,
  type VatRate,
  type WithholdingAgent,
  type WithholdingRule,
  type WithholdingTax,
} from '@/lib/types'

/**
 * The organization's pricing for incoming payments through the instant-payment rail: the fee, its VAT, the
 * withholding rules, the release schedule for merchants and the withholding agent's details. Each is a history
 * of versions; those who manage pricing add a version, and what payments were already charged never changes.
 */
export function PricingPage() {
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <PricingDetail key={active.id} organization={active} />
}

function PricingDetail({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const pricing = usePricing(organization.id)
  const canManage = organization.permissions.includes('pricing.manage')

  return (
    <div>
      <PageHeader title={t('pricing.title')} description={t('pricing.description')} />
      <div className="mt-4">
        <Alert>{t('pricing.taxNote')}</Alert>
      </div>
      <div className="mt-8 flex flex-col gap-6">
        {pricing.isPending && <LoadingState />}
        {pricing.isError && <ErrorState of={pricing} />}
        {pricing.isSuccess && (
          <>
            <FeeCard organization={organization} fee={pricing.data.fee} canManage={canManage} />
            <VatCard organization={organization} vat={pricing.data.vat} canManage={canManage} />
            <WithholdingsCard
              organization={organization}
              withholdings={pricing.data.withholdings}
              agentReady={pricing.data.agent.current !== null}
              canManage={canManage}
            />
            <ReleaseCard organization={organization} release={pricing.data.release} canManage={canManage} />
            <AgentCard organization={organization} agent={pricing.data.agent} canManage={canManage} />
          </>
        )}
      </div>
    </div>
  )
}

/** The organization's fee: the tariff in force, a new tariff or its removal for those who may, and its versions. */
function FeeCard({
  organization,
  fee,
  canManage,
}: {
  organization: Organization
  fee: History<FeeTariff>
  canManage: boolean
}) {
  const { t } = useTranslation()
  const confirm = useConfirm()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [editing, setEditing] = useState(false)
  const current = fee.current
  const charging = current !== null && current.enabled

  const remove = useMutation({
    mutationFn: () => {
      const body = { enabled: false }
      return api<FeeTariff>('/pricing/fee', {
        method: 'POST',
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
        body,
      })
    },
    onSuccess: async () => {
      renew()
      await refresh()
    },
  })

  return (
    <Card>
      <CardHeader title={t('pricing.fee.title')} description={t('pricing.fee.hint')} />
      <CardBody className="flex flex-col gap-5">
        <InForce since={current?.effectiveFrom ?? null}>
          <TariffValue organizationId={organization.id} tariff={current} none={t('tariffs.none')} />
        </InForce>
        {canManage && !editing && (
          <div className="flex flex-wrap gap-3">
            <Button variant="secondary" onClick={() => setEditing(true)}>
              <Plus className="size-4" aria-hidden />
              {t('pricing.fee.change')}
            </Button>
            {charging && (
              <Button
                variant="ghost"
                disabled={remove.isPending}
                onClick={handler(async () => {
                  if (await confirm(t('pricing.fee.removeConfirm'))) {
                    remove.mutate()
                  }
                })}
              >
                {remove.isPending ? t('pricing.fee.removing') : t('pricing.fee.remove')}
              </Button>
            )}
          </div>
        )}
        {remove.isError && <ErrorState of={remove} />}
        {canManage && editing && (
          <FeeTariffForm
            organization={organization}
            path="/pricing/fee"
            initial={current}
            idPrefix="fee"
            title={t('pricing.fee.formTitle')}
            hint={t('pricing.versionHint')}
            onClose={() => setEditing(false)}
          />
        )}
        <VersionHistory
          organizationId={organization.id}
          versions={fee.versions}
          currentId={current?.id ?? null}
          value={(version) => (
            <TariffValue organizationId={organization.id} tariff={version} none={t('pricing.fee.removed')} />
          )}
        />
      </CardBody>
    </Card>
  )
}

/** The VAT rate charged on the fee, which may be zero. */
function VatCard({
  organization,
  vat,
  canManage,
}: {
  organization: Organization
  vat: History<VatRate>
  canManage: boolean
}) {
  const { t, i18n } = useTranslation()
  const [editing, setEditing] = useState(false)
  const current = vat.current

  return (
    <Card>
      <CardHeader title={t('pricing.vat.title')} description={t('pricing.vat.hint')} />
      <CardBody className="flex flex-col gap-5">
        <InForce since={current?.effectiveFrom ?? null}>
          {current === null ? (
            t('pricing.vat.none')
          ) : (
            <span className="tabular-nums">{formatRate(t, i18n.language, current.rate)}</span>
          )}
        </InForce>
        {canManage && !editing && (
          <div>
            <Button variant="secondary" onClick={() => setEditing(true)}>
              <Plus className="size-4" aria-hidden />
              {t('pricing.vat.change')}
            </Button>
          </div>
        )}
        {canManage && editing && (
          <VatForm organization={organization} initial={current} onClose={() => setEditing(false)} />
        )}
        <VersionHistory
          organizationId={organization.id}
          versions={vat.versions}
          currentId={current?.id ?? null}
          value={(version) => (
            <span className="whitespace-nowrap tabular-nums">{formatRate(t, i18n.language, version.rate)}</span>
          )}
        />
      </CardBody>
    </Card>
  )
}

function VatForm({
  organization,
  initial,
  onClose,
}: {
  organization: Organization
  initial: VatRate | null
  onClose: () => void
}) {
  const { t, i18n } = useTranslation()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [rate, setRate] = useState(initial === null ? '' : rateInput(initial.rate, i18n.language))
  const parsed = parseRate(rate)
  const invalid = rate.trim() !== '' && parsed === null

  const save = useMutation({
    mutationFn: (body: { rate: number }) =>
      api<VatRate>('/pricing/vat', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
      }),
    onSuccess: async () => {
      renew()
      await refresh()
      onClose()
    },
  })

  return (
    <VersionForm
      title={t('pricing.vat.formTitle')}
      hint={t('pricing.versionHint')}
      onSubmit={() => {
        if (parsed !== null) save.mutate({ rate: parsed })
      }}
    >
      <div className="max-w-sm">
        <Field label={t('pricing.vat.rate')} htmlFor="vatRate" hint={t('pricing.vat.rateHint')}>
          <Input
            id="vatRate"
            inputMode="decimal"
            autoComplete="off"
            required
            placeholder={t('tariffForm.ratePlaceholder')}
            aria-invalid={invalid}
            className={cn('text-right tabular-nums', invalid && 'border-red-400')}
            value={rate}
            onChange={(event) => setRate(event.target.value)}
          />
        </Field>
      </div>
      {save.isError && <ErrorState of={save} />}
      <FormActions
        ready={parsed !== null}
        pending={save.isPending}
        submitLabel={t('pricing.vat.submit')}
        onCancel={onClose}
      />
    </VersionForm>
  )
}

/**
 * The withholding rules, oldest first as they are applied, each with its versions and, for those who may, a new
 * version; and a new rule. Rules are switched on only once the withholding agent's details exist.
 */
function WithholdingsCard({
  organization,
  withholdings,
  agentReady,
  canManage,
}: {
  organization: Organization
  withholdings: Pricing['withholdings']
  agentReady: boolean
  canManage: boolean
}) {
  const { t, i18n } = useTranslation()
  const [creating, setCreating] = useState(false)
  const rules = withholdings.rules

  return (
    <Card>
      <CardHeader title={t('pricing.withholdings.title')} description={t('pricing.withholdings.hint')} />
      <CardBody className="flex flex-col gap-4">
        <p className="text-xs text-neutral-500">
          {t('pricing.withholdings.limits', {
            on: withholdings.enabledCount,
            max: withholdings.maxEnabled,
            rate: formatRate(t, i18n.language, withholdings.enabledRate),
            maxRate: formatRate(t, i18n.language, withholdings.maxTotalRate),
          })}
        </p>
        {!agentReady && <Alert>{t('pricing.withholdings.agentRequired')}</Alert>}
        {rules.length === 0 ? (
          <p className="text-sm text-neutral-600">{t('pricing.withholdings.none')}</p>
        ) : (
          <div className="overflow-x-auto">
            <DataTable label={t('pricing.withholdings.title')}>
              <thead className="border-b border-neutral-200 text-xs text-neutral-500">
                <tr>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('pricing.withholdings.columns.tax')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('pricing.withholdings.columns.name')}
                  </th>
                  <th scope="col" className="py-2 pr-4 text-right font-medium">
                    {t('pricing.withholdings.columns.rate')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('pricing.withholdings.columns.status')}
                  </th>
                  <th scope="col" className="py-2 pr-4 font-medium">
                    {t('pricing.withholdings.columns.since')}
                  </th>
                  <th scope="col" className="py-2 font-medium">
                    <span className="sr-only">{t('pricing.withholdings.columns.details')}</span>
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {rules.map((rule) => (
                  <RuleRows
                    key={rule.id}
                    organization={organization}
                    rule={rule}
                    agentReady={agentReady}
                    canManage={canManage}
                  />
                ))}
              </tbody>
            </DataTable>
          </div>
        )}
        {canManage &&
          (creating ? (
            <NewRuleForm organization={organization} agentReady={agentReady} onClose={() => setCreating(false)} />
          ) : (
            <div>
              <Button variant="secondary" onClick={() => setCreating(true)}>
                <Plus className="size-4" aria-hidden />
                {t('pricing.withholdings.new')}
              </Button>
            </div>
          ))}
      </CardBody>
    </Card>
  )
}

function RuleStatus({ enabled }: { enabled: boolean }) {
  const { t } = useTranslation()
  return (
    <Badge className={enabled ? 'border-emerald-200 bg-emerald-50 text-emerald-800' : 'text-neutral-500'}>
      {enabled ? t('pricing.withholdings.on') : t('pricing.withholdings.off')}
    </Badge>
  )
}

/** A rule as the table shows it and, once opened, its versions and the form of a new version. */
function RuleRows({
  organization,
  rule,
  agentReady,
  canManage,
}: {
  organization: Organization
  rule: WithholdingRule
  agentReady: boolean
  canManage: boolean
}) {
  const { t, i18n } = useTranslation()
  const [open, setOpen] = useState(false)
  const current = rule.current
  const detailsId = `rule-${rule.id}`

  return (
    <>
      <tr>
        <td className="py-2.5 pr-4 whitespace-nowrap">{t(`withholdingTaxes.${rule.tax}`)}</td>
        <td className="py-2.5 pr-4">{current.name}</td>
        <td className="py-2.5 pr-4 text-right whitespace-nowrap tabular-nums">
          {formatRate(t, i18n.language, current.rate)}
        </td>
        <td className="py-2.5 pr-4">
          <RuleStatus enabled={current.enabled} />
        </td>
        <td className="py-2.5 pr-4 whitespace-nowrap text-neutral-600">
          <DateTime value={current.effectiveFrom} date />
        </td>
        <td className="py-2.5 text-right">
          <Button
            variant="ghost"
            size="sm"
            aria-expanded={open}
            aria-controls={open ? detailsId : undefined}
            aria-label={t('pricing.withholdings.detailsOf', { name: current.name })}
            onClick={() => setOpen((value) => !value)}
          >
            {open ? <ChevronDown className="size-4" aria-hidden /> : <ChevronRight className="size-4" aria-hidden />}
            {t('pricing.withholdings.details')}
          </Button>
        </td>
      </tr>
      {open && (
        <tr id={detailsId}>
          <td colSpan={6} className="bg-neutral-50 px-4 py-4">
            <div className="flex flex-col gap-4">
              <VersionHistory
                organizationId={organization.id}
                versions={rule.versions}
                currentId={current.id}
                value={(version) =>
                  t('pricing.withholdings.versionValue', {
                    name: version.name,
                    rate: formatRate(t, i18n.language, version.rate),
                    status: version.enabled ? t('pricing.withholdings.on') : t('pricing.withholdings.off'),
                  })
                }
              />
              {canManage && (
                <RuleVersionForm key={current.id} organization={organization} rule={rule} agentReady={agentReady} />
              )}
            </div>
          </td>
        </tr>
      )}
    </>
  )
}

/** A new version of a rule: its name, its rate and whether it is on. Its tax never changes. */
function RuleVersionForm({
  organization,
  rule,
  agentReady,
}: {
  organization: Organization
  rule: WithholdingRule
  agentReady: boolean
}) {
  const { t, i18n } = useTranslation()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const current = rule.current
  const [name, setName] = useState(current.name)
  const [rate, setRate] = useState(rateInput(current.rate, i18n.language))
  const [enabled, setEnabled] = useState(current.enabled)
  const parsed = parseRate(rate)
  const rateInvalid = rate.trim() !== '' && (parsed === null || parsed === 0)
  const changed = name.trim() !== current.name || parsed !== current.rate || enabled !== current.enabled
  const ready = name.trim() !== '' && parsed !== null && parsed > 0 && changed
  const prefix = `rule-${rule.id}`

  const save = useMutation({
    mutationFn: (body: { name: string; rate: number; enabled: boolean }) =>
      api<WithholdingRule>(`/pricing/withholdings/${encodeURIComponent(rule.id)}/versions`, {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
      }),
    onSuccess: async () => {
      renew()
      await refresh()
    },
  })

  return (
    <VersionForm
      title={t('pricing.withholdings.change.title')}
      hint={t('pricing.withholdings.change.hint')}
      onSubmit={() => {
        if (ready && parsed !== null) save.mutate({ name: name.trim(), rate: parsed, enabled })
      }}
    >
      <div className="grid gap-4 sm:grid-cols-2">
        <Field
          label={t('pricing.withholdings.form.name')}
          htmlFor={`${prefix}-name`}
          hint={t('pricing.withholdings.form.nameHint')}
        >
          <Input
            id={`${prefix}-name`}
            required
            maxLength={120}
            value={name}
            onChange={(event) => setName(event.target.value)}
          />
        </Field>
        <Field
          label={t('pricing.withholdings.form.rate')}
          htmlFor={`${prefix}-rate`}
          hint={t('pricing.withholdings.form.rateHint')}
        >
          <Input
            id={`${prefix}-rate`}
            inputMode="decimal"
            autoComplete="off"
            required
            placeholder={t('tariffForm.ratePlaceholder')}
            aria-invalid={rateInvalid}
            className={cn('text-right tabular-nums', rateInvalid && 'border-red-400')}
            value={rate}
            onChange={(event) => setRate(event.target.value)}
          />
        </Field>
      </div>
      <Checkbox
        id={`${prefix}-enabled`}
        label={t('pricing.withholdings.form.enabled')}
        checked={enabled}
        disabled={!agentReady && !current.enabled}
        onChange={setEnabled}
      />
      {save.isError && <ErrorState of={save} />}
      <FormActions ready={ready} pending={save.isPending} submitLabel={t('pricing.withholdings.change.submit')} />
    </VersionForm>
  )
}

/** A new rule, applied after the existing ones; it can be on from the start once the agent's details exist. */
function NewRuleForm({
  organization,
  agentReady,
  onClose,
}: {
  organization: Organization
  agentReady: boolean
  onClose: () => void
}) {
  const { t } = useTranslation()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [tax, setTax] = useState<WithholdingTax>('income')
  const [name, setName] = useState('')
  const [rate, setRate] = useState('')
  const [enabled, setEnabled] = useState(agentReady)
  const parsed = parseRate(rate)
  const rateInvalid = rate.trim() !== '' && (parsed === null || parsed === 0)
  const ready = name.trim() !== '' && parsed !== null && parsed > 0

  const create = useMutation({
    mutationFn: (body: { tax: WithholdingTax; name: string; rate: number; enabled: boolean }) =>
      api<WithholdingRule>('/pricing/withholdings', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
      }),
    onSuccess: async () => {
      renew()
      await refresh()
      onClose()
    },
  })

  return (
    <VersionForm
      title={t('pricing.withholdings.create.title')}
      hint={t('pricing.withholdings.create.hint')}
      onSubmit={() => {
        if (ready && parsed !== null)
          create.mutate({ tax, name: name.trim(), rate: parsed, enabled: enabled && agentReady })
      }}
    >
      <div className="grid gap-4 sm:grid-cols-2">
        <Field
          label={t('pricing.withholdings.form.tax')}
          htmlFor="newRuleTax"
          hint={t('pricing.withholdings.form.taxHint')}
        >
          <Select id="newRuleTax" value={tax} onChange={(event) => setTax(event.target.value as WithholdingTax)}>
            {WITHHOLDING_TAXES.map((code) => (
              <option key={code} value={code}>
                {t(`withholdingTaxes.${code}`)}
              </option>
            ))}
          </Select>
        </Field>
        <Field
          label={t('pricing.withholdings.form.name')}
          htmlFor="newRuleName"
          hint={t('pricing.withholdings.form.nameHint')}
        >
          <Input
            id="newRuleName"
            required
            maxLength={120}
            value={name}
            onChange={(event) => setName(event.target.value)}
          />
        </Field>
        <Field
          label={t('pricing.withholdings.form.rate')}
          htmlFor="newRuleRate"
          hint={t('pricing.withholdings.form.rateHint')}
        >
          <Input
            id="newRuleRate"
            inputMode="decimal"
            autoComplete="off"
            required
            placeholder={t('tariffForm.ratePlaceholder')}
            aria-invalid={rateInvalid}
            className={cn('text-right tabular-nums', rateInvalid && 'border-red-400')}
            value={rate}
            onChange={(event) => setRate(event.target.value)}
          />
        </Field>
        <div className="flex items-start sm:pt-6">
          <Checkbox
            id="newRuleEnabled"
            label={t('pricing.withholdings.form.enabled')}
            checked={enabled && agentReady}
            disabled={!agentReady}
            onChange={setEnabled}
          />
        </div>
      </div>
      {create.isError && <ErrorState of={create} />}
      <FormActions
        ready={ready}
        pending={create.isPending}
        submitLabel={t('pricing.withholdings.create.submit')}
        onCancel={onClose}
      />
    </VersionForm>
  )
}

/** The organization's default release delay for merchants; without one, the money is available at once. */
function ReleaseCard({
  organization,
  release,
  canManage,
}: {
  organization: Organization
  release: History<ReleaseDelay>
  canManage: boolean
}) {
  const { t, i18n } = useTranslation()
  const [editing, setEditing] = useState(false)
  const current = release.current
  const delayText = (delay: ReleaseDelay | null) => formatDelay(t, i18n.language, delay?.delaySeconds ?? 0)

  return (
    <Card>
      <CardHeader title={t('pricing.release.title')} description={t('pricing.release.hint')} />
      <CardBody className="flex flex-col gap-5">
        <InForce since={current?.effectiveFrom ?? null}>{delayText(current)}</InForce>
        {canManage && !editing && (
          <div>
            <Button variant="secondary" onClick={() => setEditing(true)}>
              <Plus className="size-4" aria-hidden />
              {t('pricing.release.change')}
            </Button>
          </div>
        )}
        {canManage && editing && (
          <ReleaseDelayForm
            organization={organization}
            path="/pricing/release"
            initialSeconds={current?.delaySeconds ?? 0}
            idPrefix="release"
            title={t('pricing.release.formTitle')}
            hint={t('pricing.versionHint')}
            submitLabel={t('pricing.release.submit')}
            onClose={() => setEditing(false)}
          />
        )}
        <VersionHistory
          organizationId={organization.id}
          versions={release.versions}
          currentId={current?.id ?? null}
          value={(version) => delayText(version)}
        />
      </CardBody>
    </Card>
  )
}

/** The organization's details as withholding agent, as withholding summaries show them. */
function AgentCard({
  organization,
  agent,
  canManage,
}: {
  organization: Organization
  agent: History<WithholdingAgent>
  canManage: boolean
}) {
  const { t } = useTranslation()
  const [editing, setEditing] = useState(false)
  const current = agent.current

  return (
    <Card>
      <CardHeader title={t('pricing.agent.title')} description={t('pricing.agent.hint')} />
      <CardBody className="flex flex-col gap-5">
        {current === null ? (
          <p className="text-sm text-neutral-600">{t('pricing.agent.none')}</p>
        ) : (
          <DetailList
            items={[
              { label: t('pricing.agent.legalName'), value: current.legalName },
              { label: t('pricing.agent.nit'), value: <span className="font-mono text-xs">{current.nit}</span> },
              { label: t('pricing.agent.address'), value: current.address },
              { label: t('pricing.agent.city'), value: current.city },
              { label: t('pricing.agent.since'), value: <DateTime value={current.effectiveFrom} /> },
            ]}
          />
        )}
        {canManage && !editing && (
          <div>
            <Button variant="secondary" onClick={() => setEditing(true)}>
              {current === null ? t('pricing.agent.add') : t('pricing.agent.change')}
            </Button>
          </div>
        )}
        {canManage && editing && (
          <AgentForm organization={organization} initial={current} onClose={() => setEditing(false)} />
        )}
        <VersionHistory
          organizationId={organization.id}
          versions={agent.versions}
          currentId={current?.id ?? null}
          value={(version) => t('pricing.agent.versionValue', { legalName: version.legalName, nit: version.nit })}
        />
      </CardBody>
    </Card>
  )
}

interface AgentBody {
  legalName: string
  nit: string
  address: string
  city: string
}

function AgentForm({
  organization,
  initial,
  onClose,
}: {
  organization: Organization
  initial: WithholdingAgent | null
  onClose: () => void
}) {
  const { t } = useTranslation()
  const refresh = useRefreshPricing(organization.id)
  const { keyFor, renew } = useIdempotencyKey()
  const [legalName, setLegalName] = useState(initial?.legalName ?? '')
  const [nit, setNit] = useState(initial?.nit ?? '')
  const [address, setAddress] = useState(initial?.address ?? '')
  const [city, setCity] = useState(initial?.city ?? '')
  const ready = legalName.trim() !== '' && nit.trim() !== '' && address.trim() !== '' && city.trim() !== ''

  const save = useMutation({
    mutationFn: (body: AgentBody) =>
      api<WithholdingAgent>('/pricing/agent', {
        method: 'POST',
        body,
        organizationId: organization.id,
        idempotencyKey: keyFor(body),
      }),
    onSuccess: async () => {
      renew()
      await refresh()
      onClose()
    },
  })

  return (
    <VersionForm
      title={t('pricing.agent.formTitle')}
      hint={t('pricing.agent.formHint')}
      onSubmit={() => {
        if (ready)
          save.mutate({ legalName: legalName.trim(), nit: nit.trim(), address: address.trim(), city: city.trim() })
      }}
    >
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={t('pricing.agent.legalName')} htmlFor="agentLegalName">
          <Input
            id="agentLegalName"
            required
            maxLength={200}
            value={legalName}
            onChange={(event) => setLegalName(event.target.value)}
          />
        </Field>
        <Field label={t('pricing.agent.nit')} htmlFor="agentNit" hint={t('pricing.agent.nitHint')}>
          <Input
            id="agentNit"
            required
            autoComplete="off"
            value={nit}
            onChange={(event) => setNit(event.target.value)}
          />
        </Field>
        <Field label={t('pricing.agent.address')} htmlFor="agentAddress">
          <Input
            id="agentAddress"
            required
            maxLength={200}
            value={address}
            onChange={(event) => setAddress(event.target.value)}
          />
        </Field>
        <Field label={t('pricing.agent.city')} htmlFor="agentCity">
          <Input
            id="agentCity"
            required
            maxLength={100}
            value={city}
            onChange={(event) => setCity(event.target.value)}
          />
        </Field>
      </div>
      {save.isError && <ErrorState of={save} />}
      <FormActions ready={ready} pending={save.isPending} submitLabel={t('pricing.agent.submit')} onCancel={onClose} />
    </VersionForm>
  )
}
