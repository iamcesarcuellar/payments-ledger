import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useConfirm } from '@/components/ui/confirm-dialog'
import { ErrorState } from '@/components/ui/states'
import { PackageCheck } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { NavLink } from 'react-router'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { api } from '@/lib/api'
import { cn } from '@/lib/cn'
import { handler } from '@/lib/handler'
import { queryKeys } from '@/lib/queries'
import type { Items, Organization, PayoutBatch } from '@/lib/types'

/** The two lists of the Payouts section: the payouts and their batches. */
export function PayoutTabs() {
  const { t } = useTranslation()
  const tab = ({ isActive }: { isActive: boolean }) =>
    cn(
      'rounded-md px-3 py-1.5 text-sm transition-colors',
      isActive ? 'bg-accent-50 font-medium text-accent-700' : 'text-neutral-700 hover:bg-neutral-100',
    )
  return (
    <nav aria-label={t('payouts.tabs.label')} className="flex gap-1">
      <NavLink to="/payouts" end className={tab}>
        {t('payouts.tabs.payouts')}
      </NavLink>
      <NavLink to="/payouts/batches" className={tab}>
        {t('payouts.tabs.batches')}
      </NavLink>
    </nav>
  )
}

/**
 * Closes the batch at once, for those who may: every payout requested so far goes into a batch, which the worker sends to
 * the bank within seconds. Says how many batches it made, or that no payout waited for one.
 */
export function CloseBatchNow({ organization }: { organization: Organization }) {
  const { t } = useTranslation()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const [made, setMade] = useState<PayoutBatch[] | null>(null)
  const close = useMutation({
    mutationFn: () => api<Items<PayoutBatch>>('/payouts/batches', { method: 'POST', organizationId: organization.id }),
    onSuccess: (answer) => setMade(answer.items),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.payouts(organization.id) }),
  })
  if (!organization.permissions.includes('payout.batches.close')) {
    return null
  }
  return (
    <div className="flex flex-col items-end gap-2">
      <Button
        variant="secondary"
        disabled={close.isPending}
        onClick={handler(async () => {
          if (await confirm(t('payouts.closeNow.confirm'))) {
            setMade(null)
            close.mutate()
          }
        })}
      >
        <PackageCheck className="size-4" aria-hidden />
        {close.isPending ? t('payouts.closeNow.closing') : t('payouts.closeNow.action')}
      </Button>
      {close.isError && <ErrorState of={close} />}
      {made !== null && (
        <Alert tone={made.length === 0 ? 'info' : 'success'}>
          {made.length === 0
            ? t('payouts.closeNow.none')
            : t('payouts.closeNow.made', {
                count: made.length,
                payouts: t('counts.payouts', {
                  count: made.reduce((total, batch) => total + batch.payoutCount, 0),
                }),
                numbers: made.map((batch) => `#${batch.number}`).join(', '),
              })}
        </Alert>
      )}
    </div>
  )
}
