import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useTranslation } from 'react-i18next'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, CheckCircle2, RefreshCw } from 'lucide-react'
import type { z } from 'zod'
import { PageHeader } from '@/components/shared/PageHeader'
import { ErrorState } from '@/components/shared/ErrorState'
import { PageLoader } from '@/components/shared/PageLoader'
import { PlateChip } from '@/components/shared/PlateChip'
import { Alert } from '@/components/ui/Alert'
import { Button, buttonClasses } from '@/components/ui/Button'
import { Field } from '@/components/ui/Field'
import { Input } from '@/components/ui/Input'
import { Textarea } from '@/components/ui/Textarea'
import { InlineEmpty, SectionCard } from '@/features/account/OwnerUI'
import { orderDetailsSchema, TN_DIAL_CODE, toFullMobile } from '@/features/order/orderSchemas'
import { cn } from '@/lib/cn'
import { formatDate } from '@/lib/format'
import { DELIVERY_FEE, renewalPrice } from '@/lib/pricing'
import { http } from '@/services/apiClient'
import { GOVERNORATE_OPTIONS, orderApi, orderQueryKeys } from '@/services/orderApi'
import { stickerApi, stickerQueryKeys } from '@/services/stickerApi'
import { userApi, userQueryKeys } from '@/services/userApi'
import type { Governorate, OrderResponse, StickerStyle, StickerView, UserResponse } from '@/types'
import { canRenew } from './plan'

// The account's e-mail is used, so the form doesn't ask for one.
const renewSchema = orderDetailsSchema.omit({ email: true })
type RenewValues = z.infer<typeof renewSchema>

const STYLES: StickerStyle[] = ['DARK', 'LIGHT']

/** Renew stickers for a year, cash on delivery (/stickers/renew?sticker=<id>). */
export default function RenewPage() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const stickers = useQuery({ queryKey: stickerQueryKeys.mine, queryFn: () => stickerApi.listMine() })
  const me = useQuery({ queryKey: userQueryKeys.me, queryFn: () => userApi.me() })
  const [placed, setPlaced] = useState<OrderResponse | null>(null)

  if (stickers.isError || me.isError) {
    return (
      <ErrorState
        message={t('errors.generic')}
        onRetry={() => {
          void stickers.refetch()
          void me.refetch()
        }}
      />
    )
  }
  if (!stickers.data || !me.data) return <PageLoader />

  const due = stickers.data.filter(canRenew)

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <Link to="/stickers" className="inline-flex items-center gap-1.5 text-sm font-medium text-muted-fg transition-colors hover:text-primary">
        <ArrowLeft className="h-4 w-4 rtl:rotate-180" aria-hidden />
        {t('stickers.title')}
      </Link>
      <PageHeader title={t('renewal.title')} subtitle={t('renewal.subtitle')} />

      {placed ? (
        <RenewalPlaced order={placed} />
      ) : due.length === 0 ? (
        <InlineEmpty
          icon={CheckCircle2}
          title={t('renewal.nothingDue')}
          hint={t('renewal.nothingDueHint')}
          action={
            <Link to="/stickers" className={buttonClasses({ variant: 'outline' })}>
              {t('stickers.title')}
            </Link>
          }
        />
      ) : (
        <RenewForm due={due} me={me.data} preselected={params.get('sticker')} onPlaced={setPlaced} />
      )}
    </div>
  )
}

function RenewForm({ due, me, preselected, onPlaced }: {
  due: StickerView[]
  me: UserResponse
  preselected: string | null
  onPlaced: (order: OrderResponse) => void
}) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [selected, setSelected] = useState<string[]>(() =>
    due.some((s) => s.id === preselected) ? [preselected!] : due.map((s) => s.id),
  )
  const [style, setStyle] = useState<StickerStyle>('DARK')
  // A refetch can drop a sticker that was just renewed in another tab.
  const chosen = due.filter((s) => selected.includes(s.id))
  const subtotal = renewalPrice(chosen.length)

  const { register, handleSubmit, formState: { errors } } = useForm<RenewValues>({
    resolver: zodResolver(renewSchema),
    defaultValues: {
      customerName: [me.firstName, me.lastName].filter(Boolean).join(' '),
      mobile: me.phone?.startsWith(TN_DIAL_CODE) ? me.phone.slice(TN_DIAL_CODE.length) : '',
      governorate: '',
      deliveryAddress: '',
      deliveryNotes: '',
    },
  })

  const renew = useMutation({
    mutationFn: (v: RenewValues) =>
      orderApi.renew({
        stickerIds: chosen.map((s) => s.id),
        customerName: v.customerName.trim(),
        mobile: toFullMobile(v.mobile),
        governorate: v.governorate as Governorate,
        deliveryAddress: v.deliveryAddress.trim(),
        deliveryNotes: v.deliveryNotes?.trim() || undefined,
        stickerStyle: style,
      }),
    onSuccess: (order) => {
      onPlaced(order)
      void queryClient.invalidateQueries({ queryKey: orderQueryKeys.mine })
    },
    // Also after an error: it may mean a sticker was renewed elsewhere.
    onSettled: () => queryClient.invalidateQueries({ queryKey: stickerQueryKeys.mine }),
  })

  const toggle = (id: string) =>
    setSelected((ids) => (ids.includes(id) ? ids.filter((x) => x !== id) : [...ids, id]))

  return (
    <form onSubmit={handleSubmit((v) => renew.mutate(v))} noValidate className="space-y-6">
      <SectionCard title={t('renewal.choose')}>
        <ul className="space-y-2">
          {due.map((s) => {
            const on = selected.includes(s.id)
            return (
              <li key={s.id}>
                <label
                  className={cn(
                    'flex cursor-pointer items-center gap-3 rounded-xl border p-4 transition-colors',
                    on ? 'border-primary bg-primary-soft/50' : 'border-border hover:border-primary/40',
                  )}
                >
                  <input type="checkbox" checked={on} onChange={() => toggle(s.id)} className="h-5 w-5 shrink-0 accent-primary" />
                  <span className="min-w-0 flex-1">
                    <span className="block truncate font-semibold text-heading">{s.vehicle?.nickname || t('stickers.unnamed')}</span>
                    <span className={cn('block text-sm', s.plan === 'EXPIRED' ? 'text-destructive' : 'text-muted-fg')}>
                      {t(`renewal.line.${s.plan}`, { end: formatDate(s.expiresAt!), alerts: formatDate(s.alertsUntil!) })}
                    </span>
                  </span>
                  {s.vehicle && <PlateChip plate={s.vehicle.licensePlate} />}
                </label>
              </li>
            )
          })}
        </ul>
        <p className="mt-4 text-sm leading-relaxed text-muted-fg">{t('renewal.sameQr')}</p>
      </SectionCard>

      <SectionCard title={t('order.styleTitle')}>
        <div role="radiogroup" aria-label={t('order.styleTitle')} className="grid grid-cols-2 gap-3">
          {STYLES.map((key) => (
            <label
              key={key}
              className={cn(
                'flex cursor-pointer items-center gap-3 rounded-xl border p-4 font-semibold text-heading transition-colors',
                style === key ? 'border-primary bg-primary-soft/50' : 'border-border hover:border-primary/40',
              )}
            >
              <input type="radio" name="style" checked={style === key} onChange={() => setStyle(key)} className="h-5 w-5 accent-primary" />
              <span className={cn('h-5 w-5 rounded-full', key === 'DARK' ? 'bg-heading' : 'bg-white ring-1 ring-heading/30')} aria-hidden />
              {t(key === 'DARK' ? 'order.styleDark' : 'order.styleLight')}
            </label>
          ))}
        </div>
      </SectionCard>

      <SectionCard title={t('order.deliverySection')}>
        <div className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label={t('order.fullName')} error={errors.customerName?.message}>
              <Input autoComplete="name" maxLength={100} error={Boolean(errors.customerName)} {...register('customerName')} />
            </Field>
            <Field label={`${t('order.mobile')} (${TN_DIAL_CODE})`} error={errors.mobile?.message}>
              <Input dir="ltr" inputMode="numeric" autoComplete="tel-national" maxLength={8} error={Boolean(errors.mobile)} {...register('mobile')} />
            </Field>
          </div>
          <Field label={t('order.deliveryAddress')} error={errors.deliveryAddress?.message}>
            <Input autoComplete="street-address" maxLength={255} error={Boolean(errors.deliveryAddress)} {...register('deliveryAddress')} />
          </Field>
          <Field label={t('order.governorate')} error={errors.governorate?.message}>
            <select
              aria-invalid={Boolean(errors.governorate)}
              className={cn(
                'h-11 w-full rounded-lg border bg-surface px-3 text-base text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary',
                errors.governorate ? 'border-destructive' : 'border-input-border',
              )}
              {...register('governorate')}
            >
              <option value="">{t('order.governoratePlaceholder')}</option>
              {GOVERNORATE_OPTIONS.map((g) => (
                <option key={g.value} value={g.value}>{t(`order.governorates.${g.value}`)}</option>
              ))}
            </select>
          </Field>
          <Field label={t('order.deliveryNotes')} optional={t('common.optional')} error={errors.deliveryNotes?.message}>
            <Textarea rows={2} maxLength={500} placeholder={t('order.deliveryNotesPlaceholder')} {...register('deliveryNotes')} />
          </Field>
        </div>
      </SectionCard>

      <SectionCard title={t('order.summary')}>
        <dl className="space-y-3 text-sm">
          <div className="flex justify-between gap-4">
            <dt className="text-muted-fg">{t('renewal.count', { count: chosen.length })}</dt>
            <dd className="font-semibold tabular-nums text-heading" dir="ltr">{subtotal.toFixed(2)} TND</dd>
          </div>
          <div className="flex justify-between gap-4">
            <dt className="text-muted-fg">{t('order.deliveryRow')}</dt>
            <dd className="font-semibold tabular-nums text-heading" dir="ltr">{DELIVERY_FEE.toFixed(2)} TND</dd>
          </div>
          <div className="flex items-baseline justify-between gap-4 border-t border-border pt-3">
            <dt className="font-semibold text-heading">{t('order.total')}</dt>
            <dd data-testid="renewal-total" className="text-2xl font-bold tabular-nums text-heading" dir="ltr">
              {(chosen.length ? subtotal + DELIVERY_FEE : 0).toFixed(2)} TND
            </dd>
          </div>
        </dl>
        <p className="mt-4 text-sm leading-relaxed text-muted-fg">{t('renewal.payHint')}</p>

        {renew.isError && (
          <Alert tone="error" className="mt-4">{http.humanizeError(renew.error)}</Alert>
        )}
        <Button type="submit" className="mt-5 w-full" disabled={chosen.length === 0} loading={renew.isPending}>
          <RefreshCw className="h-4 w-4" aria-hidden />
          {t('renewal.confirm')}
        </Button>
      </SectionCard>
    </form>
  )
}

function RenewalPlaced({ order }: { order: OrderResponse }) {
  const { t } = useTranslation()
  return (
    <section className="rounded-2xl border border-border bg-surface p-6 text-center shadow-card sm:p-10" role="status">
      <span className="mx-auto grid h-16 w-16 place-items-center rounded-full bg-success-soft text-success">
        <CheckCircle2 className="h-8 w-8" aria-hidden />
      </span>
      <h2 className="mt-5 text-2xl font-bold text-heading">{t('renewal.placedTitle')}</h2>
      <p className="mt-2 font-mono font-semibold text-primary" dir="ltr">{order.reference}</p>
      <p className="mt-1 font-semibold tabular-nums text-heading" dir="ltr">{Number(order.totalAmount).toFixed(2)} {order.currency}</p>
      <p className="mx-auto mt-4 max-w-md text-sm leading-relaxed text-muted-fg">{t('renewal.placedHint')}</p>
      <Link to="/orders" className={cn(buttonClasses(), 'mt-6')}>{t('orders.title')}</Link>
    </section>
  )
}
