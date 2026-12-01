import { CheckCircle2, TriangleAlert } from 'lucide-react'
import { ErrorState, LoadingState } from '@/components/ui/states'
import { useTranslation } from 'react-i18next'
import { Money } from '@/components/money'
import { Alert } from '@/components/ui/alert'
import { Card, CardBody, CardHeader } from '@/components/ui/card'
import { formatDate, formatDateTime } from '@/lib/format'
import { useReconciliationProof } from '@/lib/queries'
import { railDay } from '@/lib/reconciliation'
import type { Organization } from '@/lib/types'

/**
 * The proof of balance: the rail clearing account's balance in the ledger equals the last reconciled file's closing
 * balance, plus what is in transit, minus what the open differences add up to. What the equality leaves over is shown as
 * unexplained: it must be zero, and anything else is a defect of the product, not one more difference.
 */
export function ReconciliationProof({ organization }: { organization: Organization }) {
  const { t, i18n } = useTranslation()
  const proof = useReconciliationProof(organization.id)
  const money = (amount: number, className?: string) => (
    <Money organizationId={organization.id} amount={amount} currency="COP" className={className} />
  )
  return (
    <Card>
      <CardHeader title={t('reconciliation.proof.title')} description={t('reconciliation.proof.hint')} />
      <CardBody className="flex flex-col gap-4">
        {proof.isPending && <LoadingState />}
        {proof.isError && <ErrorState of={proof} />}
        {proof.data !== undefined && !proof.data.reconciled && <Alert>{t('reconciliation.proof.noFile')}</Alert>}
        {proof.data !== undefined && proof.data.reconciled && proof.data.file !== null && (
          <>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
              <Figure label={t('reconciliation.proof.ledgerBalance')}>
                {money(proof.data.ledgerBalance, 'text-lg font-semibold')}
              </Figure>
              <Figure label={t('reconciliation.proof.closingBalance', { number: proof.data.file.sequence })}>
                {money(proof.data.closingBalance, 'text-lg font-semibold')}
              </Figure>
              <Figure label={t('reconciliation.proof.inTransit')}>
                {money(proof.data.inTransit, 'text-lg font-semibold')}
              </Figure>
              <Figure label={t('reconciliation.proof.openDifferences', { count: proof.data.openDifferences })}>
                {money(proof.data.openAmount, 'text-lg font-semibold')}
              </Figure>
              <Figure label={t('reconciliation.proof.unexplained')}>
                {money(
                  proof.data.unexplained,
                  proof.data.holds ? 'text-lg font-semibold' : 'text-lg font-semibold text-red-700',
                )}
              </Figure>
            </div>
            <p className="text-sm text-neutral-600">{t('reconciliation.proof.equation')}</p>
            {proof.data.holds ? (
              <p className="flex items-center gap-2 text-sm text-emerald-800">
                <CheckCircle2 className="size-4" aria-hidden />
                {t('reconciliation.proof.holds', {
                  number: proof.data.file.sequence,
                  date: formatDate(railDay(proof.data.file.settlementDate), i18n.language),
                  checkedAt: formatDateTime(proof.data.checkedAt, i18n.language),
                })}
              </p>
            ) : (
              <Alert tone="error">
                <span className="flex items-center gap-2">
                  <TriangleAlert className="size-4" aria-hidden />
                  {t('reconciliation.proof.fails')}
                </span>
              </Alert>
            )}
          </>
        )}
      </CardBody>
    </Card>
  )
}

function Figure({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="min-w-0">
      <div className="text-xs text-neutral-500">{label}</div>
      <div className="mt-0.5">{children}</div>
    </div>
  )
}
