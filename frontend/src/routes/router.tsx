import { lazy, Suspense } from 'react'
import { Routes, Route } from 'react-router-dom'
import { PageLoader } from '@/components/shared/PageLoader'
import { AppLayout } from '@/components/layout/AppLayout'
import { PublicLayout } from '@/components/layout/PublicLayout'
import { AdminLayout } from '@/components/layout/AdminLayout'
import { RequireAuth, RequireAdmin, RedirectIfAuthed } from '@/routes/guards'

// ---- Public (no auth) ----
const HomePage = lazy(() => import('@/features/landing/HomePage'))
const PricingPage = lazy(() => import('@/features/pricing/PricingPage'))
const AboutPage = lazy(() => import('@/features/about/AboutPage'))
const ContactPage = lazy(() => import('@/features/contact/ContactPage'))
const OrderPage = lazy(() => import('@/features/order/OrderPage'))
const PrivacyPage = lazy(() => import('@/features/legal/PrivacyPage'))
const TermsPage = lazy(() => import('@/features/legal/TermsPage'))
const CommunicationPage = lazy(() => import('@/features/legal/CommunicationPage'))

// ---- Auth ----
const LoginPage = lazy(() => import('@/features/auth/LoginPage'))
const RegisterPage = lazy(() => import('@/features/auth/RegisterPage'))
const RegisterStickerPage = lazy(() => import('@/features/stickers/RegisterStickerPage'))
const ForgotPasswordPage = lazy(() => import('@/features/auth/ForgotPasswordPage'))
const ResetPasswordPage = lazy(() => import('@/features/auth/ResetPasswordPage'))
const VerifyEmailPage = lazy(() => import('@/features/auth/VerifyEmailPage'))
const PublicContactPage = lazy(() => import('@/features/contact/PublicContactPage'))

// ---- Owner dashboard ----
const DashboardPage = lazy(() => import('@/features/dashboard/DashboardPage'))
const VehiclesPage = lazy(() => import('@/features/vehicles/VehiclesPage'))
const VehicleFormPage = lazy(() => import('@/features/vehicles/VehicleFormPage'))
const VehicleDetailPage = lazy(() => import('@/features/vehicles/VehicleDetailPage'))
const StickersPage = lazy(() => import('@/features/stickers/StickersPage'))
const RenewPage = lazy(() => import('@/features/stickers/RenewPage'))
const MyOrdersPage = lazy(() => import('@/features/order/MyOrdersPage'))
const MessagesPage = lazy(() => import('@/features/conversations/MessagesPage'))
const ConversationDetailPage = lazy(() => import('@/features/conversations/ConversationDetailPage'))
const NotificationsPage = lazy(() => import('@/features/notifications/NotificationsPage'))
const ProfilePage = lazy(() => import('@/features/user/ProfilePage'))
const SettingsPage = lazy(() => import('@/features/user/SettingsPage'))

// ---- Admin ----
const AdminOverviewPage = lazy(() => import('@/features/admin/AdminOverviewPage'))
const AdminUsersPage = lazy(() => import('@/features/admin/AdminUsersPage'))
const AdminVehiclesPage = lazy(() => import('@/features/admin/AdminVehiclesPage'))
const AdminOrdersPage = lazy(() => import('@/features/admin/AdminOrdersPage'))
const AdminPromoCodesPage = lazy(() => import('@/features/admin/AdminPromoCodesPage'))
const AdminContactsPage = lazy(() => import('@/features/admin/AdminContactsPage'))
const AdminQrCodesPage = lazy(() => import('@/features/admin/AdminQrCodesPage'))
const AdminReportsPage = lazy(() => import('@/features/admin/AdminReportsPage'))
const AdminAuditLogsPage = lazy(() => import('@/features/admin/AdminAuditLogsPage'))

// ---- Utility ----
const ForbiddenPage = lazy(() => import('@/features/error/ForbiddenPage'))
const NotFoundPage = lazy(() => import('@/features/error/NotFoundPage'))

function withLoader(children: React.ReactNode) {
  return <Suspense fallback={<PageLoader />}>{children}</Suspense>
}

export function AppRouter() {
  return (
    <Routes>
      {/* Public */}
      <Route
        path="/"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <HomePage />
            </PublicLayout>
          </Suspense>
        }
      />
      <Route
        path="/pricing"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <PricingPage />
            </PublicLayout>
          </Suspense>
        }
      />
      <Route
        path="/about"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <AboutPage />
            </PublicLayout>
          </Suspense>
        }
      />
      <Route
        path="/contact"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <ContactPage />
            </PublicLayout>
          </Suspense>
        }
      />
      <Route
        path="/order"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <OrderPage />
            </PublicLayout>
          </Suspense>
        }
      />
      <Route
        path="/login"
        element={
          <RedirectIfAuthed>
            <Suspense fallback={<PageLoader />}>
              <LoginPage />
            </Suspense>
          </RedirectIfAuthed>
        }
      />
      <Route
        path="/register"
        element={
          <RedirectIfAuthed>
            <Suspense fallback={<PageLoader />}>
              <RegisterPage />
            </Suspense>
          </RedirectIfAuthed>
        }
      />
      <Route
        path="/register-sticker"
        element={
          <RedirectIfAuthed>
            <Suspense fallback={<PageLoader />}>
              <RegisterStickerPage />
            </Suspense>
          </RedirectIfAuthed>
        }
      />
      <Route
        path="/forgot-password"
        element={
          <Suspense fallback={<PageLoader />}>
            <ForgotPasswordPage />
          </Suspense>
        }
      />
      <Route
        path="/reset-password"
        element={
          <Suspense fallback={<PageLoader />}>
            <ResetPasswordPage />
          </Suspense>
        }
      />
      <Route
        path="/verify-email"
        element={
          <Suspense fallback={<PageLoader />}>
            <VerifyEmailPage />
          </Suspense>
        }
      />

      <Route
        path="/privacy"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <PrivacyPage />
            </PublicLayout>
          </Suspense>
        }
      />
      <Route
        path="/terms"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <TermsPage />
            </PublicLayout>
          </Suspense>
        }
      />
      <Route
        path="/communication"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicLayout>
              <CommunicationPage />
            </PublicLayout>
          </Suspense>
        }
      />

      {/* Public QR contact — core product, no layout chrome */}
      <Route
        path="/c/:token"
        element={
          <Suspense fallback={<PageLoader />}>
            <PublicContactPage />
          </Suspense>
        }
      />

      {/* Authenticated app */}
      <Route
        element={
          <RequireAuth>
            <AppLayout />
          </RequireAuth>
        }
      >
        <Route path="/dashboard" element={withLoader(<DashboardPage />)} />
        <Route path="/stickers" element={withLoader(<StickersPage />)} />
        <Route path="/stickers/renew" element={withLoader(<RenewPage />)} />
        <Route path="/orders" element={withLoader(<MyOrdersPage />)} />
        <Route path="/vehicles" element={withLoader(<VehiclesPage />)} />
        <Route path="/vehicles/new" element={withLoader(<VehicleFormPage />)} />
        <Route path="/vehicles/:id/edit" element={withLoader(<VehicleFormPage />)} />
        <Route path="/vehicles/:id" element={withLoader(<VehicleDetailPage />)} />
        <Route path="/messages" element={withLoader(<MessagesPage />)} />
        <Route path="/messages/:id" element={withLoader(<ConversationDetailPage />)} />
        <Route path="/notifications" element={withLoader(<NotificationsPage />)} />
        <Route path="/profile" element={withLoader(<ProfilePage />)} />
        <Route path="/settings" element={withLoader(<SettingsPage />)} />
        <Route path="/403" element={withLoader(<ForbiddenPage />)} />
      </Route>

      {/* Admin */}
      <Route
        element={
          <RequireAdmin>
            <AdminLayout />
          </RequireAdmin>
        }
      >
        <Route path="/admin" element={withLoader(<AdminOverviewPage />)} />
        <Route path="/admin/users" element={withLoader(<AdminUsersPage />)} />
        <Route path="/admin/vehicles" element={withLoader(<AdminVehiclesPage />)} />
        <Route path="/admin/orders" element={withLoader(<AdminOrdersPage />)} />
        <Route path="/admin/promo-codes" element={withLoader(<AdminPromoCodesPage />)} />
        <Route path="/admin/contacts" element={withLoader(<AdminContactsPage />)} />
        <Route path="/admin/qr-codes" element={withLoader(<AdminQrCodesPage />)} />
        <Route path="/admin/reports" element={withLoader(<AdminReportsPage />)} />
        <Route path="/admin/audit-logs" element={withLoader(<AdminAuditLogsPage />)} />
      </Route>

      {/* Fallback */}
      <Route path="*" element={withLoader(<NotFoundPage />)} />
    </Routes>
  )
}