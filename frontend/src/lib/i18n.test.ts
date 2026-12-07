import { describe, expect, it } from 'vitest'
import { DEFAULT_LANGUAGE, getDirection, pickLanguage } from '@/lib/i18n'

describe('pickLanguage', () => {
  it('opens in Arabic on a first visit', () => {
    expect(DEFAULT_LANGUAGE).toBe('ar')
    expect(pickLanguage(null)).toBe('ar')
    expect(getDirection(pickLanguage(null))).toBe('rtl')
  })

  it('keeps a language the visitor chose before', () => {
    expect(pickLanguage('fr')).toBe('fr')
    expect(pickLanguage('en')).toBe('en')
  })

  it('ignores anything that is not a supported language', () => {
    expect(pickLanguage('de')).toBe('ar')
    expect(pickLanguage('')).toBe('ar')
  })
})
