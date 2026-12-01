import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { RefreshCw } from 'lucide-react'
import { Alert } from '@/components/ui/Alert'
import { buttonClasses } from '@/components/ui/Button'
import { formatDate } from '@/lib/format'
import type { StickerView } from '@/types'
import { canRenew } from './plan'

/** Banner for stickers to renew, led by the one that ends first. Hidden when nothing is due. */
export function RenewalNotice({ stickers }: { stickers: StickerView[] }) {
  const { t } = useTranslation()
  const due = stickers.filter(canRenew).sort((a, b) => a.expiresAt!.localeCompare(b.expiresAt!))
  if (due.length === 0) return null
  const first = due[0]

  return (
    <Alert tone={first.plan === 'EXPIRED' ? 'error' : first.plan === 'GRACE' ? 'warning' : 'info'} title={t(`renewal.notice.${first.plan}`)}>
      <p>
        {first.vehicle && <strong dir="auto" className="text-heading">{first.vehicle.nickname || first.vehicle.licensePlate}: </strong>}
        {t(`renewal.line.${first.plan}`, { end: formatDate(first.expiresAt!), alerts: formatDate(first.alertsUntil!) })}
      </p>
      <Link to="/stickers/renew" className={buttonClasses({ size: 'sm' }) + ' mt-3'}>
        <RefreshCw className="h-4 w-4" aria-hidden />
        {t('renewal.cta')}
      </Link>
    </Alert>
  )
}
