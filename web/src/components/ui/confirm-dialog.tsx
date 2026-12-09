import { AlertTriangle } from 'lucide-react'
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'

/** What a confirmation asks: a question, what follows from it, and the words of the button that does it. */
export interface Confirmation {
  title: string
  body?: string
  confirmLabel: string
  tone?: 'default' | 'danger'
}

/** A confirmation, or just its question: then the button says "Confirm". */
type Ask = (confirmation: Confirmation | string) => Promise<boolean>

const ConfirmContext = createContext<Ask | null>(null)

/**
 * The one confirmation dialog of the panel, in place of the browser's. It is the platform's modal dialog: the rest of the
 * page is inert while it is open (the focus stays inside it), Escape cancels it, the focus starts on the safe choice and
 * goes back where it was when it closes.
 */
export function ConfirmProvider({ children }: { children: ReactNode }) {
  const { t } = useTranslation()
  const dialog = useRef<HTMLDialogElement>(null)
  const cancelButton = useRef<HTMLButtonElement>(null)
  const resolver = useRef<((answer: boolean) => void) | null>(null)
  const returnTo = useRef<HTMLElement | null>(null)
  const [current, setCurrent] = useState<Confirmation | null>(null)

  const ask = useCallback<Ask>(
    (confirmation) => {
      returnTo.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
      setCurrent(
        typeof confirmation === 'string' ? { title: confirmation, confirmLabel: t('confirm.ok') } : confirmation,
      )
      return new Promise<boolean>((resolve) => {
        resolver.current = resolve
      })
    },
    [t],
  )

  useEffect(() => {
    const element = dialog.current
    if (current !== null && element !== null && !element.open) {
      element.showModal()
      cancelButton.current?.focus()
    }
  }, [current])

  const close = (answer: boolean) => {
    dialog.current?.close()
    setCurrent(null)
    resolver.current?.(answer)
    resolver.current = null
    returnTo.current?.focus()
  }

  return (
    <ConfirmContext.Provider value={ask}>
      {children}
      <dialog
        ref={dialog}
        role="alertdialog"
        aria-labelledby="confirm-title"
        aria-describedby={current?.body === undefined ? undefined : 'confirm-body'}
        onCancel={(event) => {
          event.preventDefault()
          close(false)
        }}
        className="m-auto w-[min(28rem,calc(100vw-2rem))] rounded-lg border border-neutral-200 bg-white p-0 text-neutral-900 shadow-xl backdrop:bg-neutral-900/40"
      >
        {current !== null && (
          <div className="flex flex-col gap-4 p-6">
            <div className="flex items-start gap-3">
              {current.tone === 'danger' && (
                <AlertTriangle className="mt-0.5 size-5 shrink-0 text-red-700" aria-hidden />
              )}
              <div className="min-w-0">
                <h2 id="confirm-title" className="text-base font-semibold">
                  {current.title}
                </h2>
                {current.body !== undefined && (
                  <p id="confirm-body" className="mt-1 text-sm break-words text-neutral-700">
                    {current.body}
                  </p>
                )}
              </div>
            </div>
            <div className="flex flex-wrap justify-end gap-2">
              <Button ref={cancelButton} variant="secondary" onClick={() => close(false)}>
                {t('confirm.cancel')}
              </Button>
              <Button variant={current.tone === 'danger' ? 'dangerSolid' : 'primary'} onClick={() => close(true)}>
                {current.confirmLabel}
              </Button>
            </div>
          </div>
        )}
      </dialog>
    </ConfirmContext.Provider>
  )
}

/** Asks for a confirmation and answers whether it was given. */
export function useConfirm(): Ask {
  const ask = useContext(ConfirmContext)
  if (ask === null) {
    throw new Error('useConfirm needs the ConfirmProvider')
  }
  return ask
}
