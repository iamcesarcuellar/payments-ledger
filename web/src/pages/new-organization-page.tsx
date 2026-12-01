import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ErrorState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { useActiveOrganization } from '@/app/active-organization'
import { PageHeader } from '@/components/page-header'
import { Button } from '@/components/ui/button'
import { Card, CardBody } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { api } from '@/lib/api'
import { useIdempotencyKey } from '@/lib/idempotency'
import { queryKeys } from '@/lib/queries'
import type { Organization } from '@/lib/types'

export function NewOrganizationPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { select } = useActiveOrganization()
  const [name, setName] = useState('')
  const idempotency = useIdempotencyKey()

  const create = useMutation({
    mutationFn: (body: { name: string }) =>
      api<Organization>('/organizations', { method: 'POST', body, idempotencyKey: idempotency.keyFor(body) }),
    onSuccess: async (organization) => {
      idempotency.renew()
      select(organization.id)
      await queryClient.invalidateQueries({ queryKey: queryKeys.me })
      void navigate('/organization')
    },
  })

  return (
    <div>
      <PageHeader title={t('newOrganization.title')} description={t('newOrganization.subtitle')} />
      <Card className="mt-8 max-w-lg">
        <CardBody>
          <form
            className="flex flex-col gap-4"
            onSubmit={(event) => {
              event.preventDefault()
              create.mutate({ name })
            }}
          >
            <Field label={t('organization.name')} htmlFor="organizationName">
              <Input
                id="organizationName"
                required
                maxLength={120}
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </Field>
            {create.isError && <ErrorState of={create} />}
            <div className="flex items-center gap-3">
              <Button type="submit" disabled={create.isPending}>
                {create.isPending ? t('newOrganization.submitting') : t('newOrganization.submit')}
              </Button>
              <Link to="/" className="text-sm text-neutral-600 hover:underline">
                {t('newOrganization.cancel')}
              </Link>
            </div>
          </form>
        </CardBody>
      </Card>
    </div>
  )
}
