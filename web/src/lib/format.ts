/** Dates arrive from the API in UTC (ISO 8601) and are shown in the reader's language. */
export function formatDate(iso: string, language: string): string {
  return new Intl.DateTimeFormat(language, { dateStyle: 'medium' }).format(new Date(iso))
}
