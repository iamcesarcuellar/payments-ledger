import { Languages } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Select } from '@/components/ui/input'
import { chooseLanguage, LANGUAGES, languageOf, type Language } from '@/i18n'
import { cn } from '@/lib/cn'

/**
 * The language the panel is shown in (ADR 283): the browser's the first time, then the one chosen here, which the panel
 * remembers in this browser. Each language is offered by its own name and marked as written in it, for screen readers.
 */
export function LanguageSwitcher({ className }: { className?: string }) {
  const { t, i18n } = useTranslation()
  const language = languageOf(i18n.language) ?? 'en'
  return (
    <label className={cn('relative flex shrink-0 items-center', className)}>
      <span className="sr-only">{t('language.label')}</span>
      <Languages className="pointer-events-none absolute left-2.5 size-4 text-neutral-500" aria-hidden />
      <Select
        value={language}
        onChange={(event) => void chooseLanguage(event.target.value as Language)}
        className="h-8 w-auto pl-8"
      >
        {LANGUAGES.map(({ code, locale, name }) => (
          <option key={code} value={code} lang={locale}>
            {name}
          </option>
        ))}
      </Select>
    </label>
  )
}
