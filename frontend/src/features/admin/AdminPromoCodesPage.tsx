import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Copy, Power, PowerOff, TicketPercent } from 'lucide-react'
import { PageHeader } from '@/components/shared/PageHeader'
import { ErrorState } from '@/components/shared/ErrorState'
import { Badge, type BadgeTone } from '@/components/ui/Badge'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'
import { adminApi } from '@/services/adminApi'
import { http } from '@/services/apiClient'
import { PACK_PRICES } from '@/lib/pricing'
import type { AdminPromoCodeView, PromoStatus } from '@/types'
import { DataList, EmptyResults, Pagination, useAdminFormat, useToast, type Column } from './components/AdminList'

const PAGE_SIZE = 30
const QUERY_KEY = ['admin', 'promo-codes'] as const

const STATUS_TONE: Record<PromoStatus, BadgeTone> = {
  ACTIVE: 'success',
  NOT_STARTED: 'primary',
  EXPIRED: 'neutral',
  USED_UP: 'warning',
  DISABLED: 'danger',
}

/** YYYY-MM-DD of a local date, as <input type="date"> expects. */
function isoDay(d: Date) {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

function addDays(days: number) {
  const d = new Date()
  d.setDate(d.getDate() + days)
  return isoDay(d)
}

/** Price after the discount, as the server computes it (to the cent). */
function discounted(price: number, percent: number) {
  return (price - Math.round(price * percent) / 100).toFixed(2)
}

export default function AdminPromoCodesPage() {
  const { t } = useTranslation()
  const toast = useToast()
  const queryClient = useQueryClient()
  const [page, setPage] = useState(0)

  const list = useQuery({
    queryKey: [...QUERY_KEY, page],
    queryFn: () => adminApi.promoCodes.list(page, PAGE_SIZE),
    placeholderData: keepPreviousData,
  })

  const toggle = useMutation({
    mutationFn: (p: AdminPromoCodeView) => adminApi.promoCodes.setActive(p.id, !p.active),
    onSuccess: (p) => {
      toast.show(t(p.active ? 'admin.promo.enabledToast' : 'admin.promo.disabledToast', { code: p.code }))
      void queryClient.invalidateQueries({ queryKey: QUERY_KEY })
    },
    onError: (err) => toast.show(http.humanizeError(err), true),
  })

  async function copy(code: string) {
    try {
      await navigator.clipboard.writeText(code)
      toast.show(t('admin.promo.copied', { code }))
    } catch {
      /* clipboard unavailable */
    }
  }

  if (list.isError) return <ErrorState message={http.humanizeError(list.error)} onRetry={() => list.refetch()} />

  const statusBadge = (p: AdminPromoCodeView) => (
    <Badge tone={STATUS_TONE[p.status]}>{t(`admin.promo.status.${p.status}`)}</Badge>
  )

  const toggleButton = (p: AdminPromoCodeView) => (
    <Button
      size="sm"
      variant={p.active ? 'outline' : 'secondary'}
      loading={toggle.isPending && toggle.variables?.id === p.id}
      leftIcon={p.active ? <PowerOff className="h-4 w-4" aria-hidden /> : <Power className="h-4 w-4" aria-hidden />}
      onClick={(e) => {
        e.stopPropagation()
        toggle.mutate(p)
      }}
    >
      {t(p.active ? 'admin.promo.disable' : 'admin.promo.enable')}
    </Button>
  )

  const codeCell = (p: AdminPromoCodeView) => (
    <span className="inline-flex items-center gap-1.5">
      <span dir="ltr" className="font-mono text-sm font-semibold tracking-wide text-heading">{p.code}</span>
      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation()
          void copy(p.code)
        }}
        aria-label={t('admin.promo.copy', { code: p.code })}
        title={t('admin.promo.copy', { code: p.code })}
        className="grid h-7 w-7 place-items-center rounded-lg text-muted-fg transition-colors hover:bg-muted hover:text-heading"
      >
        <Copy className="h-3.5 w-3.5" aria-hidden />
      </button>
    </span>
  )

  const uses = (p: AdminPromoCodeView) =>
    p.maxUses == null ? t('admin.promo.usesUnlimited', { used: p.usedCount }) : `${p.usedCount} / ${p.maxUses}`

  const columns: Column<AdminPromoCodeView>[] = [
    { key: 'code', header: t('admin.promo.code'), cell: codeCell },
    { key: 'percent', header: t('admin.promo.discount'), cell: (p) => <strong className="tabular-nums text-heading">−{p.percentOff}%</strong> },
    { key: 'validity', header: t('admin.promo.validity'), cell: (p) => <Validity p={p} /> },
    { key: 'uses', header: t('admin.promo.uses'), cell: (p) => <span className="tabular-nums">{uses(p)}</span> },
    { key: 'status', header: t('admin.promo.statusHeader'), cell: statusBadge },
    { key: 'action', header: '', className: 'text-end', cell: toggleButton },
  ]

  const data = list.data
  const codes = data?.content ?? []

  return (
    <div>
      <PageHeader title={t('nav.adminPromoCodes')} subtitle={t('admin.promo.subtitle')} />

      <CreatePromoForm
        onCreated={(p) => {
          toast.show(t('admin.promo.createdToast', { code: p.code }))
          setPage(0)
          void queryClient.invalidateQueries({ queryKey: QUERY_KEY })
        }}
      />

      <h2 className="mb-3 mt-8 text-lg font-semibold text-heading">{t('admin.promo.listTitle')}</h2>
      <div className={list.isPlaceholderData ? 'opacity-60 transition-opacity' : 'transition-opacity'}>
        <DataList
          rows={codes}
          columns={columns}
          rowKey={(p) => p.id}
          rowLabel={(p) => p.code}
          loading={list.isPending}
          empty={
            <EmptyResults
              icon={<TicketPercent className="h-6 w-6" aria-hidden />}
              title={t('admin.promo.empty')}
              hint={t('admin.promo.emptyHint')}
            />
          }
          card={(p) => (
            <div className="space-y-2.5">
              <div className="flex items-start justify-between gap-3">
                {codeCell(p)}
                {statusBadge(p)}
              </div>
              <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-muted-fg">
                <strong className="tabular-nums text-heading">−{p.percentOff}%</strong>
                <Validity p={p} />
                <span className="tabular-nums">{t('admin.promo.uses')}: {uses(p)}</span>
              </div>
              <div>{toggleButton(p)}</div>
            </div>
          )}
        />
      </div>

      {data && (
        <Pagination page={page} size={PAGE_SIZE} total={data.totalElements} totalPages={data.totalPages} onPage={setPage} />
      )}
      {toast.node}
    </div>
  )
}

function Validity({ p }: { p: AdminPromoCodeView }) {
  const f = useAdminFormat()
  const day = (iso: string) => f.date(`${iso}T12:00:00`)
  return (
    <span className="whitespace-nowrap tabular-nums">
      {p.validFrom === p.validUntil ? day(p.validFrom) : `${day(p.validFrom)} → ${day(p.validUntil)}`}
    </span>
  )
}

function CreatePromoForm({ onCreated }: { onCreated: (p: AdminPromoCodeView) => void }) {
  const { t } = useTranslation()
  const [code, setCode] = useState('')
  const [percent, setPercent] = useState('20')
  const [from, setFrom] = useState(() => addDays(0))
  const [until, setUntil] = useState(() => addDays(30))
  const [maxUses, setMaxUses] = useState('')
  const [error, setError] = useState<string | null>(null)

  const pct = Number(percent)
  const pctValid = Number.isInteger(pct) && pct >= 1 && pct <= 90
  const datesValid = Boolean(from && until && until >= from)
  const maxValid = maxUses === '' || (Number.isInteger(Number(maxUses)) && Number(maxUses) >= 1)

  const create = useMutation({
    mutationFn: () =>
      adminApi.promoCodes.create({
        code: code.trim() || undefined,
        percentOff: pct,
        validFrom: from,
        validUntil: until,
        maxUses: maxUses === '' ? null : Number(maxUses),
      }),
    onSuccess: (p) => {
      setCode('')
      setMaxUses('')
      setError(null)
      onCreated(p)
    },
    onError: (err) => setError(http.humanizeError(err)),
  })

  function submit(e: FormEvent) {
    e.preventDefault()
    if (!pctValid || !datesValid || !maxValid) {
      setError(t('admin.promo.fixFields'))
      return
    }
    create.mutate()
  }

  return (
    <form onSubmit={submit} className="rounded-2xl border border-border bg-surface p-5 shadow-card sm:p-6" noValidate>
      <div className="mb-5 flex items-center gap-2.5">
        <span className="grid h-9 w-9 place-items-center rounded-xl bg-primary-soft text-primary">
          <TicketPercent className="h-5 w-5" aria-hidden />
        </span>
        <h2 className="text-base font-semibold text-heading">{t('admin.promo.createTitle')}</h2>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
        <Field id="promo-new-code" label={t('admin.promo.codeLabel')} hint={t('admin.promo.codeHint')} className="lg:col-span-2">
          <Input
            id="promo-new-code"
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase().slice(0, 32))}
            placeholder={t('admin.promo.codePlaceholder')}
            autoComplete="off"
            spellCheck={false}
            dir="ltr"
            className="font-mono uppercase tracking-wide"
          />
        </Field>
        <Field id="promo-new-percent" label={t('admin.promo.percentLabel')}>
          <Input
            id="promo-new-percent"
            type="number"
            inputMode="numeric"
            min={1}
            max={90}
            value={percent}
            error={!pctValid}
            onChange={(e) => setPercent(e.target.value)}
          />
        </Field>
        <Field id="promo-new-from" label={t('admin.promo.fromLabel')}>
          <Input id="promo-new-from" type="date" value={from} min={addDays(0)} onChange={(e) => setFrom(e.target.value)} />
        </Field>
        <Field id="promo-new-until" label={t('admin.promo.untilLabel')}>
          <Input
            id="promo-new-until"
            type="date"
            value={until}
            min={from || addDays(0)}
            error={!datesValid}
            onChange={(e) => setUntil(e.target.value)}
          />
        </Field>
        <Field id="promo-new-max" label={t('admin.promo.maxLabel')} hint={t('admin.promo.maxHint')} className="lg:col-span-2">
          <Input
            id="promo-new-max"
            type="number"
            inputMode="numeric"
            min={1}
            value={maxUses}
            error={!maxValid}
            placeholder={t('admin.promo.maxPlaceholder')}
            onChange={(e) => setMaxUses(e.target.value)}
          />
        </Field>
        <div className="flex flex-col justify-end sm:col-span-2 lg:col-span-3">
          {pctValid && (
            <p className="mb-3 text-sm text-muted-fg">
              {t('admin.promo.preview', {
                single: PACK_PRICES.SINGLE.price,
                singleAfter: discounted(PACK_PRICES.SINGLE.price, pct),
                double: PACK_PRICES.DOUBLE.price,
                doubleAfter: discounted(PACK_PRICES.DOUBLE.price, pct),
              })}
            </p>
          )}
          <div>
            <Button type="submit" loading={create.isPending} leftIcon={<TicketPercent className="h-4 w-4" aria-hidden />}>
              {t('admin.promo.create')}
            </Button>
          </div>
        </div>
      </div>

      {error && (
        <p role="alert" className="mt-4 text-sm font-medium text-destructive">
          {error}
        </p>
      )}
    </form>
  )
}

function Field({
  id,
  label,
  hint,
  className,
  children,
}: {
  id: string
  label: string
  hint?: string
  className?: string
  children: React.ReactNode
}) {
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1.5 block text-sm font-medium text-heading">
        {label}
      </label>
      {children}
      {hint && <p className="mt-1 text-xs text-muted-fg">{hint}</p>}
    </div>
  )
}
