// TypeScript mirror of the CarLink backend contracts.
// Source of truth: backend controllers + DTOs (Spring Boot /api/v1).

export type UUID = string
export type ISOInstant = string

// ---------- Shared ----------

export interface MessageResponse {
  message: string
}

export type Role = 'USER' | 'ADMIN'

export interface ApiError {
  timestamp: ISOInstant
  status: number
  code: string
  message: string
  fieldErrors?: FieldError[]
}

export interface FieldError {
  field: string
  message: string
}

// ---------- Auth ----------

export interface UserResponse {
  id: UUID
  email: string
  firstName: string
  lastName: string
  role: Role
  emailVerified: boolean
  createdAt: ISOInstant
  /** Owner's own number; serialized only to the authenticated owner. */
  phone?: string | null
  /** Alerts also go to the owner's WhatsApp (on by default). */
  whatsappAlerts?: boolean
}

/** The refresh token never reaches JavaScript: it is an HttpOnly cookie (S-09). */
export interface AuthResponse {
  accessToken: string
  expiresIn: number
  user: UserResponse
}

export interface RegisterRequest {
  email: string
  password: string
  firstName: string
  lastName: string
  phone?: string
  /** Short activation code printed under the QR; required to create an account. */
  stickerCode: string
}

export interface LoginRequest {
  email: string
  password: string
}

// ---------- User ----------

export interface UpdateProfileRequest {
  firstName: string
  lastName: string
  phone?: string
  /** Omitted leaves the setting unchanged. */
  whatsappAlerts?: boolean
}

// ---------- Vehicles ----------

export type VehicleStatus = 'ACTIVE' | 'ARCHIVED'

export interface VehicleResponse {
  id: UUID
  nickname: string | null
  brand: string | null
  model: string | null
  color: string | null
  licensePlate: string
  status: VehicleStatus
  createdAt: ISOInstant
  updatedAt: ISOInstant
}

export interface CreateVehicleRequest {
  nickname?: string
  brand?: string
  model?: string
  color?: string
  licensePlate: string
}

export interface UpdateVehicleRequest {
  nickname?: string
  brand?: string
  model?: string
  color?: string
  licensePlate?: string
}

// ---------- QR ----------

export interface QrStatusResponse {
  id: UUID
  vehicleId: UUID
  active: boolean
  activatedAt: ISOInstant
  deactivatedAt: ISOInstant | null
}

export interface QrIssuedResponse {
  /** Shown exactly once after generation. Never returned again. */
  rawToken: string
  /** The URL the QR encodes; the public page lives at {publicUrl}/c/{token}. */
  publicUrl: string
  /** base64 PNG data URI of the QR image. */
  imageDataUri: string
  qr: QrStatusResponse
}

// ---------- Orders ----------

/** Sticker packs; prices are in lib/pricing.ts (and StickerPackage.java on the server). */
export type StickerPackage = 'SINGLE' | 'DOUBLE' | 'BUSINESS'
export const STICKER_PACKAGES: StickerPackage[] = ['SINGLE', 'DOUBLE', 'BUSINESS']

export type OrderStatus = 'PLACED' | 'DELIVERED' | 'CANCELLED'

/** Sticker design chosen for the whole order (both 6 × 12 cm). */
export type StickerStyle = 'DARK' | 'LIGHT'

export type Governorate =
  | 'TUNIS'
  | 'ARIANA'
  | 'BEN_AROUS'
  | 'MANOUBA'
  | 'NABEUL'
  | 'ZAGHOUAN'
  | 'BIZERTE'
  | 'BEJA'
  | 'JENDOUBA'
  | 'LE_KEF'
  | 'SILIANA'
  | 'SOUSSE'
  | 'MONASTIR'
  | 'MAHDIA'
  | 'SFAX'
  | 'KAIROUAN'
  | 'KASSERINE'
  | 'SIDI_BOUZID'
  | 'GABES'
  | 'MEDENINE'
  | 'TATAOUINE'
  | 'GAFSA'
  | 'TOZEUR'
  | 'KEBILI'
export const GOVERNORATES: Governorate[] = [
  'TUNIS', 'ARIANA', 'BEN_AROUS', 'MANOUBA', 'NABEUL', 'ZAGHOUAN',
  'BIZERTE', 'BEJA', 'JENDOUBA', 'LE_KEF', 'SILIANA', 'SOUSSE',
  'MONASTIR', 'MAHDIA', 'SFAX', 'KAIROUAN', 'KASSERINE', 'SIDI_BOUZID',
  'GABES', 'MEDENINE', 'TATAOUINE', 'GAFSA', 'TOZEUR', 'KEBILI',
]

export interface OrderItemRequest {
  stickerPackage: StickerPackage
  quantity: number
}

export interface OrderCreateRequest {
  items: OrderItemRequest[]
  customerName: string
  mobile: string
  email: string
  governorate: Governorate
  deliveryAddress: string
  deliveryNotes?: string
  /** Defaults to DARK on the server when omitted. */
  stickerStyle?: StickerStyle
  /** Optional; checked again server-side when the order is placed. */
  promoCode?: string
}

/** Single sticker minted by an order — the raw token is shown exactly once. */
/** Admin-only: one sticker of an order, with what is printed on it. */
export interface AdminOrderStickerView {
  id: string
  status: StickerStatus
  /** False for stickers sold before the codes were stored (only hashes exist). */
  codesAvailable: boolean
  publicUrl: string | null
  /** base64 PNG data URI of the QR image. */
  imageDataUri: string | null
  /** Short code printed under the QR. */
  activationCode: string | null
}

export interface OrderItemResponse {
  stickerPackage: StickerPackage
  quantity: number
  unitPrice: string
  stickersPerPack: number
  subtotal: string
}

export interface OrderResponse {
  reference: string
  status: OrderStatus
  totalAmount: string
  currency: string
  createdAt: ISOInstant
  items: OrderItemResponse[]
  stickerStyle: StickerStyle
  promoCode: string | null
  /** Already included in totalAmount. */
  discountAmount: string
}

/** Token-free, PII-free order summary used for status checks. */
export interface OrderSummaryResponse {
  reference: string
  status: OrderStatus
  totalAmount: string
  currency: string
  stickerCount: number
  createdAt: ISOInstant
}

/** RENEWAL adds a year to existing stickers (reprinted with the same QR code). */
export type OrderKind = 'NEW' | 'RENEWAL'

/** One purchase in the signed-in owner's history (no buyer PII, no tokens). */
export interface MyOrderResponse {
  reference: string
  status: OrderStatus
  totalAmount: string
  currency: string
  createdAt: ISOInstant
  items: OrderItemResponse[]
  stickerCount: number
  /** How many of this order's stickers this account has activated. */
  activatedCount: number
  stickerStyle: StickerStyle
  kind: OrderKind
}

// ---------- Stickers ----------

export type StickerStatus = 'UNBOUND' | 'BOUND' | 'DEACTIVATED'

/** Whether a scanned/typed sticker code is still claimable. */
export type StickerResolveState = 'CLAIMABLE' | 'BOUND'

export interface StickerResolveRequest {
  /** Raw QR token (scan) or short activation code (manual entry). */
  code: string
}

export interface StickerResolveResponse {
  state: StickerResolveState
}

export interface ActivateStickerRequest {
  licensePlate: string
  nickname?: string
  brand?: string
  model?: string
  color?: string
}

export interface StickerView {
  id: UUID
  status: StickerStatus
  boundAt: ISOInstant | null
  deactivatedAt: ISOInstant | null
  /** The owner's own car — absent when the sticker isn't bound. */
  vehicle: VehicleResponse | null
  orderReference: string | null
  /** End of the paid year; null before the first activation. */
  expiresAt: ISOInstant | null
  /** When alerts stop if the sticker isn't renewed. */
  alertsUntil: ISOInstant | null
  plan: PlanState
  /** A renewal order is waiting to be delivered. */
  renewalPending: boolean
}

/** GRACE: the year is over but alerts still work. EXPIRED: alerts are off. */
export type PlanState = 'NONE' | 'ACTIVE' | 'DUE' | 'GRACE' | 'EXPIRED'

/** Renew the signed-in owner's stickers; the price and e-mail come from the server. */
export interface RenewalRequest {
  stickerIds: UUID[]
  customerName: string
  mobile: string
  governorate: Governorate
  deliveryAddress: string
  deliveryNotes?: string
  stickerStyle: StickerStyle
}

// ---------- Public / contact ----------

export type ContactChannel = 'SMS' | 'WHATSAPP'

/** Lifecycle state of the resolved token (physical sticker or legacy QR). */
export type QrPublicState = 'BOUND' | 'UNBOUND' | 'DEACTIVATED' | 'EXPIRED'

export interface QrPublicView {
  state: QrPublicState
  /** Null while the sticker is UNBOUND / DEACTIVATED — no data can leak. */
  vehicle: {
    nickname: string | null
    brand: string | null
    model: string | null
    color: string | null
  } | null
  /** Channels every alert goes out on, e.g. ['SMS', 'WHATSAPP']; empty when not BOUND. */
  channels: ContactChannel[]
  /** Per reason: characters of the note that fit in the SMS (BOUND only). */
  smsNoteLimits?: Record<string, number>
}

export type ContactReason = 'BLOCKING' | 'LIGHTS' | 'LEFT_OPEN' | 'HIT_CAR' | 'WINDOWS_OPEN' | 'CHILD_OR_PET' | 'OTHER'

export interface ContactSubmitRequest {
  /** Ignored by the server (alerts go on every channel); kept for older servers. */
  channel?: ContactChannel
  message: string
  reason: ContactReason
}

export interface ContactSubmitResponse {
  conversationId: UUID
  status: AlertDeliveryStatus
  message: string
}

export type ReportReason = 'SPAM' | 'ABUSE' | 'OTHER'

export interface ReportSubmitRequest {
  conversationId: UUID
  reason: ReportReason
  details?: string
}

// ---------- Conversations ----------

/** SENT = accepted by the SMS provider, delivery not confirmed yet; DELIVERED = confirmed. */
export type ConversationStatus = 'PENDING' | 'SENT' | 'DELIVERED' | 'FAILED' | 'EXPIRED'

/**
 * What the visitor may know about the alert they just sent. REFUSED: the phone
 * operator refused the note's content (the visitor should change the note).
 */
export type AlertDeliveryStatus = 'DELIVERED' | 'SENT' | 'FAILED' | 'REFUSED'

export interface ConversationSummaryResponse {
  id: UUID
  vehicleId: UUID
  vehicleNickname: string | null
  channel: ContactChannel
  status: ConversationStatus
  unread: boolean
  expiresAt: ISOInstant
  createdAt: ISOInstant
  lastMessagePreview: string | null
}

export interface ConversationMessageResponse {
  id: UUID
  content: string
  reason: string
  createdAt: ISOInstant
}

export interface ConversationDetailResponse {
  id: UUID
  vehicleId: UUID
  vehicleNickname: string | null
  channel: ContactChannel
  status: ConversationStatus
  unread: boolean
  expiresAt: ISOInstant
  createdAt: ISOInstant
  messages: ConversationMessageResponse[]
  /** How the alert went on each channel; READ exists only on WhatsApp. */
  deliveries?: ConversationDelivery[]
}

export type DeliveryStatus = 'SENT' | 'DELIVERED' | 'READ' | 'FAILED'

export interface ConversationDelivery {
  channel: ContactChannel
  status: DeliveryStatus
}

// ---------- Admin ----------

/** Spring Data page envelope. */
export interface PageResponse<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface AdminOrderView {
  reference: string
  status: OrderStatus
  totalAmount: string
  currency: string
  stickerCount: number
  customerName: string
  email: string
  mobile: string
  governorate: string
  deliveryAddress: string
  deliveryNotes: string | null
  createdAt: ISOInstant
  items: OrderItemResponse[]
  stickerStyle: StickerStyle
  kind: OrderKind
  promoCode: string | null
  discountAmount: string
}

export interface AdminContactView {
  id: string
  name: string
  email: string
  mobile: string | null
  reason: string
  note: string | null
  createdAt: ISOInstant
}

export interface AdminUserResponse {
  id: UUID
  email: string
  firstName: string
  lastName: string
  role: Role
  active: boolean
  emailVerified: boolean
  createdAt: ISOInstant
  vehicleCount: number
}

/** Admin fleet view: vehicle + owner identity + activity counters (never the owner's phone). */
export interface AdminVehicleView {
  id: UUID
  nickname: string | null
  brand: string | null
  model: string | null
  color: string | null
  licensePlate: string
  status: VehicleStatus
  createdAt: ISOInstant
  updatedAt: ISOInstant
  owner: {
    id: UUID
    firstName: string
    lastName: string
    email: string
    active: boolean
  }
  stickerCount: number
  conversationCount: number
  unreadCount: number
  lastContactAt: ISOInstant | null
}

export type ReportStatus = 'OPEN' | 'REVIEWED' | 'CLOSED'

export interface ReportSummaryResponse {
  id: UUID
  reason: ReportReason
  status: ReportStatus
  details: string | null
  reporterIp: string
  createdAt: ISOInstant
  conversationId: UUID | null
  conversationChannel: ContactChannel | null
  vehicleNickname: string | null
}

export interface ReportDetailResponse {
  id: UUID
  reason: ReportReason
  status: ReportStatus
  details: string | null
  reporterIp: string
  createdAt: ISOInstant
  conversation: {
    conversationId: UUID
    channel: ContactChannel
    conversationStatus: ConversationStatus
    createdAt: ISOInstant
    vehicleNickname: string | null
    messageCount: number
    lastMessageContent: string
  } | null
}

export interface AdminStatsResponse {
  usersTotal: number
  usersActive: number
  usersAdmins: number
  vehiclesTotal: number
  vehiclesActive: number
  qrTotal: number
  qrActive: number
  conversationsTotal: number
  conversationsPending: number
  conversationsSent: number
  conversationsFailed: number
  conversationsExpired: number
  messagesTotal: number
  reportsOpen: number
  reportsReviewed: number
  reportsClosed: number
  reportsOpenVsTotal: number
  // Sales analytics
  ordersTotal: number
  ordersPlaced: number
  ordersDelivered: number
  ordersCancelled: number
  totalRevenue: number
  revenueThisMonth: number
  // Time series
  monthlySales: Array<{ month: string; orders: number; revenue: number }>
  // Geographic
  salesByGovernorate: Array<{ governorate: string; count: number; revenue: number }>
  // User behavior
  dailyRegistrations: Array<{ date: string; count: number }>
  hourlyActivity: Array<{ hour: number; count: number }>
  conversionRate: number
}

/** Admin QR-sticker view: order + owner + vehicle (never tokens, codes or phone). */
export interface AdminStickerView {
  id: UUID
  status: StickerStatus
  /** Backfilled from a pre-sticker QR code: no printed activation code. */
  legacy: boolean
  createdAt: ISOInstant
  boundAt: ISOInstant | null
  deactivatedAt: ISOInstant | null
  expiresAt: ISOInstant | null
  order: {
    reference: string
    customerName: string
    status: OrderStatus
    createdAt: ISOInstant
  } | null
  owner: {
    id: UUID
    firstName: string
    lastName: string
    email: string
    active: boolean
  } | null
  vehicle: {
    id: UUID
    nickname: string | null
    brand: string | null
    model: string | null
    color: string | null
    licensePlate: string
    status: VehicleStatus
  } | null
}

export type AdminStickerCounts = Record<StickerStatus, number>

// ---------- Admin dashboard ----------

export type DashboardDays = 7 | 30 | 90 | 365

/** A metric for the selected window and the window just before it. */
export interface DashboardKpi {
  value: number
  previous: number
}

export interface DashboardSlice {
  name: string
  count: number
  amount: string
}

export interface AdminDashboardResponse {
  days: DashboardDays
  granularity: 'day' | 'week' | 'month'
  timeZone: string
  generatedAt: ISOInstant
  kpis: {
    revenue: DashboardKpi
    deliveredRevenue: DashboardKpi
    orders: DashboardKpi
    averageOrderValue: DashboardKpi
    stickersSold: DashboardKpi
    activations: DashboardKpi
    newUsers: DashboardKpi
    newVehicles: DashboardKpi
    contacts: DashboardKpi
    deliveryRate: DashboardKpi
  }
  /** `bucket` is an ISO date (YYYY-MM-DD), start of the day/week/month. */
  sales: { bucket: string; orders: number; revenue: string; stickers: number }[]
  growth: { bucket: string; users: number; vehicles: number; activations: number }[]
  contacts: { bucket: string; sent: number; failed: number; other: number }[]
  ordersByStatus: DashboardSlice[]
  packageMix: DashboardSlice[]
  governorates: DashboardSlice[]
  contactReasons: DashboardSlice[]
  contactsByHour: number[]
  stickers: { issued: number; everActivated: number; bound: number; unbound: number; deactivated: number }
  snapshot: {
    usersTotal: number
    usersActive: number
    vehiclesTotal: number
    vehiclesActive: number
    ordersPending: number
    ordersPendingValue: string
    reportsOpen: number
    contactsFailed: number
  }
  recentOrders: {
    reference: string
    customerName: string
    governorate: string
    totalAmount: string
    currency: string
    status: OrderStatus
    createdAt: ISOInstant
  }[]
}

export interface AuditLogResponse {
  id: UUID
  action: string
  entityType: string
  entityId: UUID
  actorEmail: string | null
  ipAddress: string
  userAgent: string
  details: Record<string, unknown> | null
  createdAt: ISOInstant
}

// Enumerations shared with server enum names.

export const CONTACT_CHANNELS: ContactChannel[] = ['SMS', 'WHATSAPP']
export const REPORT_STATUSES: ReportStatus[] = ['OPEN', 'REVIEWED', 'CLOSED']
export const REPORT_REASONS: ReportReason[] = ['SPAM', 'ABUSE', 'OTHER']

/* ----------------------------- Promo codes ----------------------------- */

export type PromoStatus = 'ACTIVE' | 'NOT_STARTED' | 'EXPIRED' | 'USED_UP' | 'DISABLED'

export interface AdminPromoCodeView {
  id: string
  code: string
  percentOff: number
  /** First and last day (YYYY-MM-DD, Tunisia) the code works. */
  validFrom: string
  validUntil: string
  maxUses: number | null
  usedCount: number
  active: boolean
  status: PromoStatus
  createdAt: string
}

export interface PromoCodeCreateRequest {
  /** Blank = generated by the server. */
  code?: string
  percentOff: number
  validFrom: string
  validUntil: string
  maxUses?: number | null
}

/** Display-only price of a basket with a code; the server prices the order again. */
export interface PromoCheckResponse {
  code: string
  percentOff: number
  subtotal: number
  discount: number
  deliveryFee: number
  total: number
}
