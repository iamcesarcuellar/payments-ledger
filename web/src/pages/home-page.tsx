import { useTranslation } from 'react-i18next'
import { useActiveOrganization } from '@/app/active-organization'
import { NoOrganization } from '@/components/no-organization'
import { PageHeader } from '@/components/page-header'
import { RoleBadge } from '@/components/role-badge'
import { Card, CardBody } from '@/components/ui/card'

/** The overview. It says plainly that there is nothing to show until the ledger records activity. */
export function HomePage() {
  const { t } = useTranslation()
  const { active } = useActiveOrganization()
  if (active === undefined) {
    return <NoOrganization />
  }
  return (
    <div>
      <PageHeader title={t('home.title')} description={active.name} />
      <Card className="mt-8">
        <CardBody>
          <h2 className="text-base font-semibold text-neutral-900">{t('home.emptyTitle')}</h2>
          <p className="mt-1 max-w-prose text-sm text-neutral-600">{t('home.emptyBody')}</p>
          <dl className="mt-6 flex items-center gap-2 text-sm">
            <dt className="text-neutral-500">{t('home.yourRole')}</dt>
            <dd>
              <RoleBadge role={active.role} />
            </dd>
          </dl>
        </CardBody>
      </Card>
    </div>
  )
}
