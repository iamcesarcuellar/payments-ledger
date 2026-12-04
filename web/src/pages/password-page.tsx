import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { PageHeader } from '@/components/page-header'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardBody } from '@/components/ui/card'
import { Field } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { ErrorState } from '@/components/ui/states'
import { api } from '@/lib/api'
import { PASSWORD_LIMITS, useAuthSettings } from '@/lib/queries'

interface PasswordChange {
  currentPassword: string
  newPassword: string
}

/**
 * The signed-in person changes their own password (ADR 205): the current one, then the new one twice, so that a typing
 * mistake is caught here, since a forgotten password cannot be recovered yet. The API ends the person's other sessions;
 * this one goes on. The form is emptied once the change is done.
 */
export function PasswordPage() {
  const { t } = useTranslation()
  const settings = useAuthSettings()
  const minLength = settings.data?.passwordMinLength ?? PASSWORD_LIMITS.min
  const maxLength = settings.data?.passwordMaxLength ?? PASSWORD_LIMITS.max
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [again, setAgain] = useState('')
  const mismatch = again !== '' && again !== next

  const change = useMutation({
    mutationFn: (body: PasswordChange) => api<void>('/me/password', { method: 'PUT', body }),
    onSuccess: () => {
      setCurrent('')
      setNext('')
      setAgain('')
    },
  })

  return (
    <div>
      <PageHeader title={t('password.title')} description={t('password.subtitle')} />
      <Card className="mt-8 max-w-xl">
        <CardBody>
          <form
            className="flex flex-col gap-4"
            onSubmit={(event) => {
              event.preventDefault()
              if (next !== again) {
                return
              }
              change.mutate({ currentPassword: current, newPassword: next })
            }}
          >
            <Field label={t('password.current')} htmlFor="currentPassword">
              <Input
                id="currentPassword"
                type="password"
                autoComplete="current-password"
                required
                maxLength={maxLength}
                value={current}
                onChange={(event) => setCurrent(event.target.value)}
              />
            </Field>
            <Field label={t('password.new')} htmlFor="newPassword" hint={t('auth.passwordHint', { min: minLength })}>
              <Input
                id="newPassword"
                type="password"
                autoComplete="new-password"
                required
                minLength={minLength}
                maxLength={maxLength}
                value={next}
                onChange={(event) => setNext(event.target.value)}
              />
            </Field>
            <Field label={t('password.again')} htmlFor="newPasswordAgain">
              <Input
                id="newPasswordAgain"
                type="password"
                autoComplete="new-password"
                required
                minLength={minLength}
                maxLength={maxLength}
                value={again}
                aria-invalid={mismatch}
                onChange={(event) => setAgain(event.target.value)}
              />
            </Field>
            {mismatch && <Alert tone="warning">{t('password.mismatch')}</Alert>}
            {change.isError && <ErrorState of={change} />}
            {change.isSuccess && <Alert tone="success">{t('password.changed')}</Alert>}
            <div>
              <Button type="submit" disabled={change.isPending || mismatch}>
                {change.isPending ? t('password.submitting') : t('password.submit')}
              </Button>
            </div>
          </form>
        </CardBody>
      </Card>
    </div>
  )
}
