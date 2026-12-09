import { LANGUAGES, loadLanguage } from '@/i18n'

// The panel downloads only its reader's language; the unit tests read every language it has, so all are there first.
await Promise.all(LANGUAGES.map(({ code }) => loadLanguage(code)))
