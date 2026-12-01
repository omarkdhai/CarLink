import type { StickerView } from '@/types'

/** Whether the owner can order a renewal now (the server checks the same rule). */
export function canRenew(s: StickerView): boolean {
  return s.status === 'BOUND' && !s.renewalPending && (s.plan === 'DUE' || s.plan === 'GRACE' || s.plan === 'EXPIRED')
}
