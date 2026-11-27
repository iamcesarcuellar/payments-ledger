import { ArrowLeft, Printer } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { DetailList } from '@/components/detail-list'
import { WithholdingLines } from '@/components/merchant-pricing'
import { NoOrganization } from '@/components/no-organization'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { formatDateTime } from '@/lib/format'
import { isMissingData } from '@/lib/pricing'
import { problemMessage } from '@/lib/problems'
import { useWithholdingCertificate } from '@/lib/queries'
import type { Organization } from '@/lib/types'

const YEAR = /^\d{4}$/

/**
 * A merchant's withholding summary of a taxable year, laid out to be printed: the withholding agent, the merchant,
 * the city and the concept of the payments, and one line per rule as it was applied. Printing leaves out the
 * panel's navigation and this page's own actions.
 */
export function CertificatePage() {
  const { walletId = '', year = '' } = useParams()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return <Certificate key={`${active.id}/${walletId}/${year}`} organization={active} walletId={walletId} year={year} />
}

function Certificate({ organization, walletId, year }: { organization: Organization; walletId: string; year: string }) {
  const { t, i18n } = useTranslation()
  const valid = YEAR.test(year)
  const certificate = useWithholdingCertificate(organization.id, walletId, valid ? Number.parseInt(year, 10) : 0, valid)

  const back = (
    <Link to={`/wallets/${walletId}`} className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:underline print:hidden">
      <ArrowLeft className="size-4" aria-hidden />
      {t('certificate.back')}
    </Link>
  )

  if (!valid) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert tone="error">{t('problems.invalid-parameter')}</Alert>
      </div>
    )
  }
  if (certificate.isPending) {
    return <p className="text-sm text-neutral-500">{t('app.loading')}</p>
  }
  if (certificate.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert tone={isMissingData(certificate.error) ? 'info' : 'error'}>{problemMessage(t, certificate.error)}</Alert>
      </div>
    )
  }

  const data = certificate.data

  return (
    <div>
      <div className="flex items-center justify-between gap-4 print:hidden">
        {back}
        <Button variant="secondary" onClick={() => window.print()}>
          <Printer className="size-4" aria-hidden />
          {t('certificate.print')}
        </Button>
      </div>
      <article className="mt-6 rounded-lg border border-neutral-200 bg-white px-8 py-8 print:mt-0 print:rounded-none print:border-0 print:px-0 print:py-0">
        <header className="border-b border-neutral-200 pb-4">
          <h1 className="text-xl font-semibold tracking-tight text-neutral-900">{t('certificate.title', { year: data.year })}</h1>
          <p className="mt-1 text-sm text-neutral-600">
            {t('certificate.generatedAt', { date: formatDateTime(data.generatedAt, i18n.language) })}
          </p>
        </header>
        <div className="mt-6 grid gap-8 sm:grid-cols-2 print:grid-cols-2">
          <section>
            <h2 className="mb-3 text-sm font-semibold text-neutral-900">{t('certificate.agent')}</h2>
            <DetailList
              items={[
                { label: t('certificate.legalName'), value: data.agent.legalName },
                { label: t('certificate.nit'), value: <span className="font-mono text-xs">{data.agent.nit}</span> },
                { label: t('certificate.address'), value: data.agent.address },
              ]}
            />
          </section>
          <section>
            <h2 className="mb-3 text-sm font-semibold text-neutral-900">{t('certificate.merchant')}</h2>
            <DetailList
              items={[
                { label: t('certificate.name'), value: data.merchant.name },
                { label: t('certificate.documentType'), value: t(`documentTypes.${data.merchant.document.type}`) },
                { label: t('certificate.documentNumber'), value: <span className="font-mono text-xs">{data.merchant.document.number}</span> },
              ]}
            />
          </section>
        </div>
        <section className="mt-8">
          <DetailList
            items={[
              { label: t('certificate.year'), value: String(data.year) },
              { label: t('certificate.city'), value: data.city },
              { label: t('certificate.concept'), value: t(`paymentConcepts.${data.paymentConcept}`) },
            ]}
          />
        </section>
        <section className="mt-8">
          <h2 className="mb-3 text-sm font-semibold text-neutral-900">{t('certificate.withholdings')}</h2>
          <WithholdingLines organizationId={organization.id} certificate={data} />
        </section>
        <footer className="mt-8 flex flex-col gap-2 border-t border-neutral-200 pt-4 text-xs text-neutral-600">
          <p>{t('certificate.legalNote')}</p>
          <p>{t('certificate.syntheticNote')}</p>
        </footer>
      </article>
    </div>
  )
}
