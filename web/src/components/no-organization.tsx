import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card, CardBody } from '@/components/ui/card'

export function NoOrganization() {
  const { t } = useTranslation()
  return (
    <Card>
      <CardBody>
        <h1 className="text-base font-semibold text-neutral-900">{t('noOrganization.title')}</h1>
        <p className="mt-1 text-sm text-neutral-600">{t('noOrganization.body')}</p>
        <Link to="/organizations/new" className="mt-4 inline-block text-sm font-medium text-accent-700 hover:underline">
          {t('noOrganization.create')}
        </Link>
      </CardBody>
    </Card>
  )
}
