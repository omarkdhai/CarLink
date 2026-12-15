import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useMutation } from '@tanstack/react-query'
import { Check, Loader2, TicketPercent, X } from 'lucide-react'
import { orderApi } from '@/services/orderApi'
import { http } from '@/services/apiClient'
import { cn } from '@/lib/cn'
import type { OrderItemRequest } from '@/types'

/** A promo code the server accepted for this basket. */
export interface AppliedPromo {
  code: string
  percentOff: number
}

/** Max characters a code can have (mirrors PromoCheckRequest on the server). */
const MAX_CODE = 32

/**
 * "Promo code" input with an Apply button. The server checks the code against
 * the basket (existence, dates, use limit); the page then shows the discount.
 * The order is checked again when it is placed, so this is display only.
 */
export function PromoCodeField({
  items,
  applied,
  discount,
  eligible,
  error,
  onApplied,
  onRemove,
}: {
  items: OrderItemRequest[]
  applied: AppliedPromo | null
  /** Discount in TND for the current basket. */
  discount: number
  /** False for packs a code never applies to (the business pack). */
  eligible: boolean
  /** An error raised outside this field, e.g. the code was refused at checkout. */
  error?: string | null
  onApplied: (promo: AppliedPromo) => void
  onRemove: () => void
}) {
  const { t } = useTranslation()
  const [value, setValue] = useState('')
  const [localError, setLocalError] = useState<string | null>(null)

  const check = useMutation({
    mutationFn: (code: string) => orderApi.checkPromo(code, items),
    onSuccess: (res) => {
      setLocalError(null)
      setValue('')
      onApplied({ code: res.code, percentOff: res.percentOff })
    },
    onError: (err) => setLocalError(http.humanizeError(err)),
  })

  const code = value.trim().toUpperCase()
  const shownError = localError ?? error ?? null

  if (applied) {
    return (
      <div className="rounded-2xl border border-success/40 bg-success-soft p-3.5">
        <div className="flex items-center gap-3">
          <span className="grid h-8 w-8 shrink-0 place-items-center rounded-full bg-success text-white">
            <Check className="h-4 w-4" aria-hidden />
          </span>
          <div className="min-w-0 flex-1">
            <p className="text-sm font-semibold text-heading">
              <span dir="ltr" className="font-mono tracking-wide">{applied.code}</span>
              <span className="ms-2 text-success">−{applied.percentOff}%</span>
            </p>
            <p className="text-xs text-muted-fg">
              {eligible
                ? t('order.promo.applied', { amount: discount.toFixed(2) })
                : t('order.promo.notForThisPack')}
            </p>
          </div>
          <button
            type="button"
            onClick={() => {
              setLocalError(null)
              onRemove()
            }}
            aria-label={t('order.promo.remove')}
            title={t('order.promo.remove')}
            className="grid h-8 w-8 shrink-0 place-items-center rounded-full text-muted-fg transition-colors hover:bg-white hover:text-heading"
          >
            <X className="h-4 w-4" aria-hidden />
          </button>
        </div>
      </div>
    )
  }

  return (
    <div>
      <label htmlFor="promo-code" className="mb-2 flex items-center gap-2 text-sm font-semibold text-heading">
        <TicketPercent className="h-4 w-4 text-primary" aria-hidden />
        {t('order.promo.label')}
      </label>
      <form
        className="flex gap-2"
        onSubmit={(e) => {
          e.preventDefault()
          if (code && !check.isPending) check.mutate(code)
        }}
      >
        <input
          id="promo-code"
          value={value}
          onChange={(e) => {
            setValue(e.target.value.slice(0, MAX_CODE))
            setLocalError(null)
          }}
          placeholder={t('order.promo.placeholder')}
          autoComplete="off"
          autoCapitalize="characters"
          spellCheck={false}
          dir="ltr"
          aria-invalid={Boolean(shownError)}
          aria-describedby={shownError ? 'promo-code-error' : undefined}
          className={cn(
            'h-11 min-w-0 flex-1 rounded-xl border bg-surface px-3.5 font-mono text-sm uppercase tracking-wide text-heading placeholder:font-sans placeholder:normal-case placeholder:tracking-normal placeholder:text-muted-fg focus:outline-none focus:ring-2 focus:ring-primary/40',
            shownError ? 'border-destructive' : 'border-border',
          )}
        />
        <button
          type="submit"
          disabled={!code || check.isPending}
          className="inline-flex h-11 shrink-0 items-center gap-1.5 rounded-xl border border-primary px-4 text-sm font-semibold text-primary transition-colors hover:bg-primary hover:text-white disabled:pointer-events-none disabled:opacity-50"
        >
          {check.isPending && <Loader2 className="h-4 w-4 animate-spin" aria-hidden />}
          {t('order.promo.apply')}
        </button>
      </form>
      {shownError && (
        <p id="promo-code-error" role="alert" className="mt-2 text-xs font-medium text-destructive">
          {shownError}
        </p>
      )}
    </div>
  )
}
