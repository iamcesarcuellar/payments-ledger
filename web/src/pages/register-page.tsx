import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ErrorState } from '@/components/ui/states'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { AuthLayout } from '@/components/auth-layout'
import { Button } from '@/components/ui/button'
import { Field } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { api } from '@/lib/api'
import { PASSWORD_LIMITS, queryKeys, useAuthSettings } from '@/lib/queries'
import type { Me } from '@/lib/types'

interface Registration {
  displayName: string
  email: string
  password: string
  organizationName: string
}

export function RegisterPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [form, setForm] = useState<Registration>({ displayName: '', email: '', password: '', organizationName: '' })
  const update = (field: keyof Registration) => (event: { target: { value: string } }) =>
    setForm((current) => ({ ...current, [field]: event.target.value }))
  const settings = useAuthSettings()
  const minLength = settings.data?.passwordMinLength ?? PASSWORD_LIMITS.min
  const maxLength = settings.data?.passwordMaxLength ?? PASSWORD_LIMITS.max

  const register = useMutation({
    mutationFn: (body: Registration) => api<Me>('/auth/register', { method: 'POST', body }),
    onSuccess: (me) => {
      queryClient.setQueryData(queryKeys.me, me)
      void navigate('/', { replace: true })
    },
  })

  return (
    <AuthLayout title={t('auth.register.title')} subtitle={t('auth.register.subtitle')}>
      <form
        className="flex flex-col gap-4"
        onSubmit={(event) => {
          event.preventDefault()
          register.mutate(form)
        }}
      >
        <Field label={t('auth.fields.displayName')} htmlFor="displayName">
          <Input
            id="displayName"
            autoComplete="name"
            required
            maxLength={120}
            value={form.displayName}
            onChange={update('displayName')}
          />
        </Field>
        <Field label={t('auth.fields.email')} htmlFor="email">
          <Input
            id="email"
            type="email"
            autoComplete="email"
            required
            maxLength={254}
            value={form.email}
            onChange={update('email')}
          />
        </Field>
        <Field label={t('auth.fields.password')} htmlFor="password" hint={t('auth.passwordHint', { min: minLength })}>
          <Input
            id="password"
            type="password"
            autoComplete="new-password"
            required
            minLength={minLength}
            maxLength={maxLength}
            value={form.password}
            onChange={update('password')}
          />
        </Field>
        <Field label={t('auth.fields.organizationName')} htmlFor="organizationName">
          <Input
            id="organizationName"
            required
            maxLength={120}
            value={form.organizationName}
            onChange={update('organizationName')}
          />
        </Field>
        {register.isError && <ErrorState of={register} />}
        <Button type="submit" disabled={register.isPending}>
          {register.isPending ? t('auth.register.submitting') : t('auth.register.submit')}
        </Button>
      </form>
      <p className="mt-6 text-sm text-neutral-600">
        {t('auth.register.haveAccount')}{' '}
        <Link to="/login" className="font-medium text-accent-700 hover:underline">
          {t('auth.register.login')}
        </Link>
      </p>
    </AuthLayout>
  )
}
