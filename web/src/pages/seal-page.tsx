import { ArrowLeft } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { Actor } from '@/components/actor'
import { DateTime } from '@/components/date-time'
import { DetailList } from '@/components/detail-list'
import { Identifier } from '@/components/identifier'
import { Money } from '@/components/money'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useSeal } from '@/lib/queries'
import type { Organization } from '@/lib/types'

/** One seal of the ledger: what it covers, its fingerprints and the one before it, as an entry links to it. */
export function SealPage() {
  const { number = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <SealDetail key={`${active.id}/${number}`} organization={active} number={number} />
}

function SealDetail({ organization, number }: { organization: Organization; number: string }) {
  const { t } = useTranslation()
  const seal = useSeal(organization.id, number)
  const back = (
    <Link to="/seals" className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline">
      <ArrowLeft className="size-4" aria-hidden />
      {t('seal.back')}
    </Link>
  )
  if (seal.isPending) {
    return <LoadingState />
  }
  if (seal.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <ErrorState of={seal} />
      </div>
    )
  }
  const data = seal.data
  return (
    <div className="flex flex-col gap-6">
      {back}
      <PageHeader title={t('seal.title', { number: data.number })} description={t('seal.description')} />
      <Card>
        <CardHeader title={t('seal.details')} />
        <CardBody>
          <DetailList
            items={[
              { label: t('seal.sealedAt'), value: <DateTime value={data.sealedAt} /> },
              { label: t('seal.sealedBy'), value: <Actor organization={organization} id={data.sealedBy} /> },
              {
                label: t('seal.entries'),
                value: t('seal.entryCount', {
                  entries: t('counts.entries', { count: data.entryCount }),
                  lines: t('counts.lines', { count: data.lineCount }),
                }),
              },
              {
                label: t('seal.totals'),
                value: (
                  <ul className="flex flex-col gap-0.5">
                    {data.totals.map((total) => (
                      <li key={total.currency}>
                        <Money organizationId={organization.id} amount={total.debits} currency={total.currency} />
                      </li>
                    ))}
                  </ul>
                ),
              },
              { label: t('seal.entriesSha256'), value: <Identifier value={data.entriesSha256} full /> },
              { label: t('seal.sha256'), value: <Identifier value={data.sha256} full /> },
              {
                label: t('seal.previous'),
                value:
                  data.previousSha256 === null ? (
                    t('seal.first')
                  ) : (
                    <span className="flex flex-col gap-1">
                      <Link to={`/seals/${data.number - 1}`} className="text-accent-700 hover:underline">
                        {t('seal.title', { number: data.number - 1 })}
                      </Link>
                      <Identifier value={data.previousSha256} full />
                    </span>
                  ),
              },
              {
                label: t('seal.range'),
                value: (
                  <span className="flex flex-col gap-1">
                    <Link to={`/entries/${data.firstEntryId}`} className="text-accent-700 hover:underline">
                      {t('seal.firstEntry')}
                    </Link>
                    <Link to={`/entries/${data.lastEntryId}`} className="text-accent-700 hover:underline">
                      {t('seal.lastEntry')}
                    </Link>
                  </span>
                ),
              },
            ]}
          />
        </CardBody>
      </Card>
    </div>
  )
}
