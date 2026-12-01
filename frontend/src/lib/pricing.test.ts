import { describe, expect, it } from 'vitest'
import { DELIVERY_FEE, PACK_PRICES, packSaving, singlesPrice } from './pricing'

describe('pricing', () => {
  it('matches the server prices (StickerPackageTest.java)', () => {
    expect(PACK_PRICES).toEqual({
      SINGLE: { price: 29, stickers: 1 },
      DOUBLE: { price: 49, stickers: 2 },
      BUSINESS: { price: 450, stickers: 20 },
    })
    expect(DELIVERY_FEE).toBe(7)
  })

  it('computes the crossed-out price and the saving from the single price', () => {
    expect([singlesPrice('DOUBLE'), packSaving('DOUBLE')]).toEqual([58, 9])
    expect([singlesPrice('BUSINESS'), packSaving('BUSINESS')]).toEqual([580, 130])
    expect(packSaving('SINGLE')).toBe(0)
  })
})
