import { useRef } from 'react'
import { useTranslation } from 'react-i18next'
import {
  AlertTriangle,
  AppWindow,
  Baby,
  BatteryFull,
  CarFront,
  Check,
  ChevronLeft,
  CircleHelp,
  DoorOpen,
  Lightbulb,
  Link2,
  MessageCircle,
  MessageSquare,
  Signal,
  Wifi,
} from 'lucide-react'
import { canAnimate, gsap, MQ, useGSAP } from '@/lib/gsap'
import { cn } from '@/lib/cn'
import stickerDark from '@/assets/carlink-sticker-dark.png'
import carlinkLogo from '@/assets/CarLink-logo.svg'

/** How long each step stays on screen while the demo plays by itself. */
export const HOW_STEP_MS = 4800

/** The public contact form's reasons, in its order and with its icons. */
const REASONS = [
  { key: 'BLOCKING', icon: CarFront },
  { key: 'LIGHTS', icon: Lightbulb },
  { key: 'LEFT_OPEN', icon: DoorOpen },
  { key: 'HIT_CAR', icon: AlertTriangle },
  { key: 'WINDOWS_OPEN', icon: AppWindow },
  { key: 'CHILD_OR_PET', icon: Baby },
  { key: 'OTHER', icon: CircleHelp },
] as const

/**
 * The alert exactly as owners receive it. Alerts are always sent in Derja
 * (AlertSms + the carlink_alert WhatsApp template), so it is not translated.
 */
const ALERT = { reason: '🚧 كرهبتك سادّة عليّ', note: '💬 نستناك قدام الكرهبة' }

/** Height the SMS banner takes above the WhatsApp chat, in px. */
const SMS_SPACE = 92

/**
 * The "How CarLink works" phone: a camera scanning the sticker, the problem
 * being picked on the contact form, then the alert arriving by SMS and
 * WhatsApp. The markup is each screen's final state, so reduced-motion users
 * see the whole story; GSAP only plays the way there.
 */
export function HowPhone({ step }: { step: number }) {
  const { t, i18n } = useTranslation()
  const scope = useRef<HTMLDivElement>(null)
  const prev = useRef<number | null>(null)
  const timeline = useRef<gsap.core.Timeline | null>(null)

  useGSAP(
    () => {
      const root = scope.current
      if (!root) return
      const q = gsap.utils.selector(root)
      const layers = q('[data-screen]') as HTMLElement[]
      const from = prev.current
      prev.current = step

      // Stop the previous step's motion and put every part back at rest.
      timeline.current?.kill()
      gsap.set(q('[data-anim], [data-tap]'), { clearProps: 'transform,opacity,visibility' })
      layers.forEach((el, i) => gsap.set(el, { autoAlpha: i === step ? 1 : 0, xPercent: 0, scale: 1, zIndex: i === step ? 2 : 1 }))
      if (!canAnimate() || !window.matchMedia(MQ.MOTION).matches) return

      const rtl = document.documentElement.dir === 'rtl'
      const forward = from === null || step > from || (from === layers.length - 1 && step === 0)
      const dir = (forward ? 1 : -1) * (rtl ? -1 : 1)
      const incoming = layers[step]
      const outgoing = from === null || from === step ? null : layers[from]
      const tl = gsap.timeline()
      timeline.current = tl

      if (outgoing) {
        gsap.set(outgoing, { autoAlpha: 1 })
        tl.to(outgoing, { xPercent: -22 * dir, scale: 0.94, autoAlpha: 0, duration: 0.55, ease: 'power3.inOut' }, 0)
        tl.fromTo(incoming, { xPercent: 100 * dir }, { xPercent: 0, duration: 0.65, ease: 'power3.out' }, 0)
      }

      if (step === 0) {
        // The camera finds the sticker, locks on the QR and offers the link.
        tl.from(q('[data-anim="sticker"]'), { scale: 0.82, rotate: -9, y: 22, duration: 1.2, ease: 'power3.out' }, 0.25)
          .from(q('[data-anim="frame"]'), { scale: 1.45, opacity: 0, duration: 0.7, ease: 'back.out(1.5)' }, 1.1)
          .fromTo(q('[data-anim="beam"]'), { top: '4%', opacity: 1 }, { top: '94%', duration: 0.8, ease: 'sine.inOut', yoyo: true, repeat: 1, immediateRender: false }, 1.6)
          .to(q('[data-anim="beam"]'), { opacity: 0, duration: 0.2 })
          .from(q('[data-anim="link"]'), { scale: 0.5, y: 14, opacity: 0, duration: 0.5, ease: 'back.out(2)' }, 3.2)
      } else if (step === 1) {
        // The problems appear, a finger picks the first one, then taps Send.
        tl.from(q('[data-anim="option"]'), { y: 16, opacity: 0, duration: 0.45, stagger: 0.06, ease: 'power3.out' }, 0.4)
          .from(q('[data-anim="picked"]'), { opacity: 0, duration: 0.25 }, 1.9)
          .from(q('[data-anim="check"]'), { scale: 0, duration: 0.45, ease: 'back.out(2.4)' }, 1.9)
          .fromTo(q('[data-tap="reason"]'), { scale: 0.3, opacity: 0.6 }, { scale: 1.9, opacity: 0, duration: 0.8, immediateRender: false }, 1.75)
          .fromTo(q('[data-tap="send"]'), { scale: 0.3, opacity: 0.7 }, { scale: 2.2, opacity: 0, duration: 0.8, immediateRender: false }, 3.4)
          .to(q('[data-anim="send"]'), { scale: 0.95, duration: 0.14, yoyo: true, repeat: 1, ease: 'power2.inOut' }, 3.4)
      } else {
        // The SMS drops in and nudges the chat down, then WhatsApp gets it too.
        tl.from(q('[data-anim="chat"]'), { y: -SMS_SPACE, duration: 0.7, ease: 'power3.inOut' }, 0.8)
          .from(q('[data-anim="sms"]'), { yPercent: -150, opacity: 0, duration: 0.7, ease: 'back.out(1.4)' }, 0.8)
          .from(q('[data-anim="bubble"]'), { scale: 0.6, y: 18, opacity: 0, duration: 0.55, ease: 'back.out(1.7)' }, 2)
      }
    },
    { dependencies: [step, i18n.language], scope },
  )

  const dark = step === 0

  return (
    <div
      ref={scope}
      role="img"
      aria-label={t(`landing.how${step + 1}Title`)}
      className="relative"
    >
      <div
        aria-hidden
        className="pointer-events-none absolute left-1/2 top-1/2 -z-10 h-[92%] w-[92%] -translate-x-1/2 -translate-y-1/2 rounded-full"
        style={{ background: 'radial-gradient(circle, rgba(37,99,235,0.16) 0%, rgba(37,99,235,0.06) 55%, transparent 72%)' }}
      />
      <div
        aria-hidden
        className="relative w-[248px] rounded-[34px] bg-[#292724] p-[6px] shadow-[0_28px_70px_rgba(15,23,42,0.35)] transition-transform duration-500 ease-[cubic-bezier(.22,1,.36,1)] hover:-translate-y-1.5 sm:w-[268px]"
      >
        <div className="relative h-[524px] select-none overflow-hidden rounded-[29px] bg-[#0b1220] sm:h-[566px]">
          {/* 1. Camera scanning the sticker */}
          <div
            data-screen
            className="absolute inset-0 flex flex-col items-center justify-center gap-5 overflow-hidden pt-8"
            style={{ background: 'radial-gradient(circle at 50% 42%, #334155 0%, #1e293b 45%, #0b1220 100%)' }}
          >
            <div data-anim="sticker" className="relative w-[164px] sm:w-[176px]">
              <img
                src={stickerDark}
                alt=""
                width={1417}
                height={2598}
                draggable={false}
                className="block h-auto w-full rounded-[16px] shadow-[0_24px_50px_rgba(0,0,0,0.5)]"
              />
              {/* Scan frame, placed over the QR area of the sticker art */}
              <div data-anim="frame" className="absolute left-[9.5%] top-[33%] h-[43.5%] w-[81%]">
                <span className="absolute left-0 top-0 h-6 w-6 rounded-tl-lg border-l-[3px] border-t-[3px] border-[#60a5fa]" />
                <span className="absolute right-0 top-0 h-6 w-6 rounded-tr-lg border-r-[3px] border-t-[3px] border-[#60a5fa]" />
                <span className="absolute bottom-0 left-0 h-6 w-6 rounded-bl-lg border-b-[3px] border-l-[3px] border-[#60a5fa]" />
                <span className="absolute bottom-0 right-0 h-6 w-6 rounded-br-lg border-b-[3px] border-r-[3px] border-[#60a5fa]" />
                <span
                  data-anim="beam"
                  className="absolute inset-x-1.5 top-[4%] h-0.5 rounded-full bg-[#60a5fa] opacity-0 shadow-[0_0_14px_3px_rgba(96,165,250,0.75)]"
                />
              </div>
            </div>
            <span
              data-anim="link"
              className="inline-flex items-center gap-1.5 rounded-full bg-primary px-4 py-2 text-xs font-bold text-white shadow-[0_10px_26px_rgba(37,99,235,0.5)]"
            >
              <Link2 className="h-3.5 w-3.5" />
              {t('landing.howPhoneOpen')}
            </span>
          </div>

          {/* 2. Contact form: picking the problem */}
          <div data-screen className="invisible absolute inset-0 overflow-hidden bg-white px-3 pt-10">
            <img src={carlinkLogo} alt="" draggable={false} className="mx-auto h-5 w-auto" />
            <p className="mt-2 text-center text-[13px] font-bold leading-tight text-heading">{t('contact.scanTitle')}</p>
            <div className="mt-2 flex items-center gap-2 rounded-lg border border-border bg-muted/30 px-2 py-1.5">
              <CarFront className="h-4 w-4 shrink-0 text-muted-fg" />
              <span className="text-[11px] font-bold text-heading" dir="ltr">Toyota RAV4</span>
            </div>
            <p className="mb-1.5 mt-2.5 flex items-center gap-1.5 text-[11px] font-bold text-heading">
              <span className="grid h-4 w-4 place-items-center rounded-full bg-primary text-[9px] text-white">1</span>
              {t('contact.reason')}
            </p>
            <div className="flex flex-col gap-1">
              {REASONS.map(({ key, icon: Icon }, i) => (
                <div
                  key={key}
                  data-anim="option"
                  className="relative flex min-h-[35px] items-center sm:min-h-[43px] gap-2 rounded-lg border-[1.5px] border-border px-1.5 py-1 text-[10.5px] font-semibold leading-tight text-foreground"
                >
                  {i === 0 && (
                    <span data-anim="picked" className="absolute -inset-[1.5px] rounded-lg border-[1.5px] border-primary bg-primary-soft" />
                  )}
                  <span className="relative grid h-6 w-6 shrink-0 place-items-center rounded-md bg-muted text-muted-fg">
                    <Icon className="h-3.5 w-3.5" />
                    {i === 0 && (
                      <span data-anim="check" className="absolute inset-0 grid place-items-center rounded-md bg-primary text-white">
                        <Check className="h-3.5 w-3.5" />
                      </span>
                    )}
                  </span>
                  <span className="relative min-w-0">{t(`contact.reasons.${key}`)}</span>
                  {i === 0 && <Tap name="reason" className="end-5" />}
                </div>
              ))}
            </div>
            <div
              data-anim="send"
              className="relative mt-2 grid h-9 place-items-center rounded-lg bg-primary text-xs font-bold text-white"
            >
              {t('contact.sendContact')}
              <Tap name="send" className="start-1/2 -ms-4 bg-white" />
            </div>
          </div>

          {/* 3. The alert, by SMS and on WhatsApp */}
          <div data-screen className="invisible absolute inset-0 overflow-hidden bg-[#e2e8f0]">
            <div
              data-anim="sms"
              className="absolute inset-x-2 top-10 z-10 flex h-[76px] items-start gap-2.5 rounded-2xl bg-white p-2.5 shadow-[0_10px_30px_rgba(15,23,42,0.18)]"
            >
              <span className="grid h-8 w-8 shrink-0 place-items-center rounded-lg bg-success text-white">
                <MessageSquare className="h-4 w-4" />
              </span>
              <div className="min-w-0 flex-1">
                <p className="flex items-center justify-between gap-2 text-[9px] font-semibold text-muted-fg">
                  <span dir="ltr">CarLink · SMS</span>
                  <span>{t('landing.howPhoneNow')}</span>
                </p>
                <div dir="rtl" lang="ar" className="mt-0.5 text-[11px] leading-[1.5] text-heading">
                  <p className="truncate font-bold">{ALERT.reason}</p>
                  <p className="truncate">{ALERT.note}</p>
                </div>
              </div>
            </div>

            {/* Taller than the screen by SMS_SPACE, so it can start higher without a gap */}
            <div
              data-anim="chat"
              className="absolute inset-x-0 flex flex-col bg-[#efeae2]"
              style={{ top: 32 + SMS_SPACE, bottom: -SMS_SPACE }}
            >
              <div className="flex items-center gap-2 border-b border-black/5 bg-white px-2.5 py-2">
                <ChevronLeft className="h-4 w-4 shrink-0 text-muted-fg rtl:rotate-180" />
                <span className="grid h-8 w-8 shrink-0 place-items-center rounded-full bg-heading text-xs font-black text-white">C</span>
                <span className="min-w-0 flex-1 text-xs font-bold leading-tight text-heading" dir="ltr">CarLink</span>
                <span className="inline-flex items-center gap-1 rounded-full bg-[#dcfce7] px-2 py-1 text-[9px] font-bold text-[#166534]">
                  <MessageCircle className="h-3 w-3" />
                  WhatsApp
                </span>
              </div>
              <div className="px-3 pt-4">
                <div
                  data-anim="bubble"
                  className="w-[92%] origin-top-left rounded-2xl rounded-ss-sm bg-white p-3 shadow-[0_2px_6px_rgba(15,23,42,0.12)] rtl:origin-top-right"
                >
                  <div dir="rtl" lang="ar" className="space-y-1 text-[12px] leading-relaxed text-heading">
                    <p className="font-bold">🚗 تنبيه CarLink</p>
                    <p>{ALERT.reason}</p>
                    <p>{ALERT.note}</p>
                    <p className="pt-1.5 text-[11px] text-muted-fg">التنبيه موجود زادة في حسابك على CarLink.</p>
                  </div>
                  <p className="mt-1 text-end text-[9px] text-muted-fg" dir="ltr">9:41</p>
                </div>
              </div>
            </div>
          </div>

          {/* Status bar */}
          <div
            className={cn(
              'absolute inset-x-0 top-0 z-20 flex h-8 items-center justify-between px-5 pt-2 text-[9px] font-semibold transition-colors duration-500',
              dark ? 'text-white' : 'text-heading',
            )}
          >
            <span dir="ltr">9:41</span>
            <span className="inline-flex items-center gap-[3px]">
              <Signal className="h-3 w-3" />
              <Wifi className="h-3 w-3" />
              <BatteryFull className="h-3.5 w-3.5" />
            </span>
          </div>

          {/* Dynamic island */}
          <span className="absolute left-1/2 top-2 z-30 h-5 w-[78px] -translate-x-1/2 rounded-full bg-[#080909]">
            <span
              className="absolute right-2 top-1.5 h-2 w-2 rounded-full"
              style={{ background: 'radial-gradient(circle at 35% 30%, #526981 0%, #13202b 28%, #080c12 60%)' }}
            />
          </span>

          {/* Home indicator */}
          <span
            className={cn(
              'absolute bottom-2 left-1/2 z-20 h-1 w-[92px] -translate-x-1/2 rounded-full transition-colors duration-500',
              dark ? 'bg-white/80' : 'bg-[#292929]',
            )}
          />
        </div>
      </div>
    </div>
  )
}

/** A finger-tap ripple: invisible at rest, played by the step's timeline. */
function Tap({ name, className }: { name: 'reason' | 'send'; className?: string }) {
  return (
    <span
      data-tap={name}
      className={cn('pointer-events-none absolute top-1/2 -mt-4 h-8 w-8 rounded-full bg-primary opacity-0', className)}
    />
  )
}
