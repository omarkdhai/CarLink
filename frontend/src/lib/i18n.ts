import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import fr from '@/locales/fr.json'
import en from '@/locales/en.json'
import ar from '@/locales/ar.json'

/**
 * Internationalization: Arabic is the default language for a first visit.
 * A language the visitor picked in the switcher is remembered in
 * localStorage ('carlink.lang') and wins on later visits. Arabic is RTL; the
 * `lang` and `dir` attributes of <html> follow the active language.
 */
export const SUPPORTED_LANGUAGES = [
  { code: 'ar', label: 'العربية', short: 'AR' },
  { code: 'fr', label: 'Français', short: 'FR' },
  { code: 'en', label: 'English', short: 'EN' },
] as const

export type LanguageCode = (typeof SUPPORTED_LANGUAGES)[number]['code']

export const DEFAULT_LANGUAGE: LanguageCode = 'ar'

/** The visitor's remembered choice if it is a supported language, else Arabic. */
export function pickLanguage(saved: string | null): LanguageCode {
  return SUPPORTED_LANGUAGES.some((l) => l.code === saved) ? (saved as LanguageCode) : DEFAULT_LANGUAGE
}

function readSaved(): string | null {
  try {
    return localStorage.getItem('carlink.lang')
  } catch {
    return null // storage blocked (private mode, strict settings)
  }
}

const detected = pickLanguage(readSaved())

i18n.use(initReactI18next).init({
  resources: {
    fr: { translation: fr },
    en: { translation: en },
    ar: { translation: ar },
  },
  lng: detected,
  fallbackLng: 'fr',
  interpolation: {
    escapeValue: false, // React already escapes
  },
  returnNull: false,
})

export function getDirection(lng: string): 'ltr' | 'rtl' {
  return lng === 'ar' ? 'rtl' : 'ltr'
}

export function applyDocumentDirection(lng: string): void {
  document.documentElement.lang = lng
  document.documentElement.dir = getDirection(lng)
}

i18n.on('languageChanged', applyDocumentDirection)
applyDocumentDirection(i18n.language)

export default i18n