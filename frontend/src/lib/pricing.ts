import type { StickerPackage } from '@/types'

/**
 * The only place prices live in the frontend. They are for display: the server
 * always computes the real total, so these must match StickerPackage.java and
 * OrderService.DELIVERY_FEE.
 */
export const PACK_PRICES: Record<StickerPackage, { price: number; stickers: number }> = {
  SINGLE: { price: 29, stickers: 1 },
  DOUBLE: { price: 49, stickers: 2 },
  BUSINESS: { price: 450, stickers: 20 },
}

/** Flat delivery fee (TND), added once per order. */
export const DELIVERY_FEE = 7

/**
 * Price of renewing this many stickers, without delivery: the cheapest mix of
 * packs. Mirrors RenewalPricing.java.
 */
export function renewalPrice(count: number): number {
  const { SINGLE, DOUBLE, BUSINESS } = PACK_PRICES
  const rest = count % BUSINESS.stickers
  const small = Math.floor(rest / 2) * DOUBLE.price + (rest % 2) * SINGLE.price
  return Math.floor(count / BUSINESS.stickers) * BUSINESS.price + Math.min(small, BUSINESS.price)
}

/** What the pack's stickers would cost if each were bought as a single. */
export function singlesPrice(pkg: StickerPackage) {
  return PACK_PRICES.SINGLE.price * PACK_PRICES[pkg].stickers
}

/** What the pack saves compared with buying its stickers one by one. */
export function packSaving(pkg: StickerPackage) {
  return singlesPrice(pkg) - PACK_PRICES[pkg].price
}
