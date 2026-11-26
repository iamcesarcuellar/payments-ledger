import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import type { Role } from '@/lib/types'

/** Roles come from the API as codes and are always shown through their translation. */
export function RoleBadge({ role }: { role: Role }) {
  const { t } = useTranslation()
  return <Badge>{t(`roles.${role}`)}</Badge>
}
