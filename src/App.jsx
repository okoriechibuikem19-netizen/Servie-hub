import { AuthProvider } from './context/AuthContext.jsx'
import RequireAuth from './components/RequireAuth.jsx'
import DemoProviderWorkspace from './pages/DemoProviderWorkspace.jsx'
import { RegisterPage, LoginPage } from './pages/AuthPages.jsx'
import ContactPage from './pages/ContactPage.jsx'
import { BrowserRouter, Link, Route, Routes } from 'react-router-dom'
import SiteLayout from './components/SiteLayout.jsx'
import HomePage from './pages/HomePage.jsx'
import ProvidersPage from './pages/ProvidersPage.jsx'
import ProviderProfilePage from './pages/ProviderProfilePage.jsx'
import { BookingFormPage, BookingConfirmationPage, BookingsPage } from './pages/BookingPages.jsx'
import ProviderWorkspacePage from './pages/ProviderWorkspaceManager.jsx'
import JoinProviderPage from './pages/JoinProviderPage.jsx'
import { DemoCheckoutPage, PaymentReturnPage } from './pages/PaymentPages.jsx'
import { ForgotPasswordPage, ResetPasswordPage, VerifyEmailPage } from './pages/AccountPages.jsx'
import { PrivacyPage, TermsPage } from './pages/LegalPages.jsx'
import AdminSupportPage from './pages/AdminSupportPage.jsx'
import { AdminArtisans, AdminLayout, AdminMessages, AdminOverview, AdminPhotos, AdminReviews } from './pages/AdminPages.jsx'

export default function App() {
  return (
    <BrowserRouter><AuthProvider>
      <Routes>
        <Route element={<SiteLayout />}>
          <Route path="/" element={<HomePage />} />
          <Route path="/providers" element={<ProvidersPage />} />
          <Route path="/providers/:id" element={<ProviderProfilePage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/contact" element={<ContactPage />} />
          <Route path="/terms" element={<TermsPage />} />
          <Route path="/privacy" element={<PrivacyPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route path="/verify-email" element={<VerifyEmailPage />} />
          <Route element={<RequireAuth />}>
          <Route path="/book/:providerId" element={<BookingFormPage />} />
          <Route path="/booking-confirmation/:id" element={<BookingConfirmationPage />} />
          <Route path="/bookings" element={<BookingsPage />} />
          <Route path="/provider" element={<ProviderWorkspacePage />} />
          <Route path="/demo-provider" element={<DemoProviderWorkspace />} />
          <Route path="/join-provider" element={<JoinProviderPage />} />
          <Route path="/demo-checkout/:reference" element={<DemoCheckoutPage />} />
          <Route path="/payment-return" element={<PaymentReturnPage />} />
          <Route path="/admin" element={<AdminLayout />}>
            <Route index element={<AdminOverview />} />
            <Route path="artisans" element={<AdminArtisans />} />
            <Route path="photos" element={<AdminPhotos />} />
            <Route path="reviews" element={<AdminReviews />} />
            <Route path="support" element={<AdminSupportPage />} />
            <Route path="messages" element={<AdminMessages />} />
          </Route>
          </Route>
          <Route path="*" element={<main className="page-shell"><div className="empty-state"><h1>Page not found</h1><p>That Service Hub page does not exist.</p><Link className="button button-primary" to="/">Go home</Link></div></main>} />
        </Route>
      </Routes>
    </AuthProvider></BrowserRouter>
  )
}
