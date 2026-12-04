import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { AppShell } from './AppShell'
import { AuthPage } from '../features/auth/AuthPage'
import { CheckoutPage } from '../features/booking/CheckoutPage'
import { HistoryPage } from '../features/booking/HistoryPage'
import { HomePage } from '../features/movies/HomePage'
import { MovieDetailPage } from '../features/movies/MovieDetailPage'
import { NotFoundPage } from './NotFoundPage'
import { PaymentResultPage } from '../features/booking/PaymentResultPage'
import { SeatPage } from '../features/booking/SeatPage'
import { ShowtimesPage } from '../features/booking/ShowtimesPage'
import { SuccessPage } from '../features/booking/SuccessPage'
import { AdminLayout } from '../features/admin/AdminLayout'
import { AdminOverview } from '../features/admin/AdminPages'
import { TicketManagement } from '../features/admin/TicketManagement'
import { AdminLoginPage } from '../features/auth/AdminLoginPage'
import { RequireAdmin } from '../features/auth/AdminAuthContext'
import { RequireAuth } from '../features/auth/RequireAuth'
import { ShowtimePublishing } from '../features/admin/ShowtimePublishing'
import { CinemaManager } from '../features/admin/CinemaManager'
import { MovieManager } from '../features/admin/MovieManager'
import { CinemaManagerAccounts } from '../features/admin/CinemaManagerAccounts'
import { ChangePasswordPage } from '../features/auth/ChangePasswordPage'

function ScheduleRedirect() {
  const { search } = useLocation()
  return <Navigate to={{ pathname: '/admin/showtimes', search }} replace />
}

export default function App() {
  return <Routes>
    <Route path="admin/login" element={<AdminLoginPage />} />
    <Route element={<RequireAdmin />}>
      <Route path="admin" element={<AdminLayout />}>
        <Route index element={<AdminOverview />} />
        <Route path="movies" element={<MovieManager />} />
        <Route path="cinema-managers" element={<CinemaManagerAccounts />} />
        <Route path="cinemas" element={<CinemaManager />} />
        <Route path="showtimes" element={<ShowtimePublishing />} />
        <Route path="tickets" element={<TicketManagement />} />
        <Route path="bookings" element={<Navigate to="/admin/tickets" replace />} />
        <Route path="payments" element={<Navigate to="/admin/tickets" replace />} />
        <Route path="publishing" element={<ScheduleRedirect />} />
      </Route>
    </Route>
    <Route element={<AppShell />}>
      <Route index element={<HomePage />} />
      <Route path="movies/:movieId" element={<MovieDetailPage />} />
      <Route path="showtimes" element={<ShowtimesPage />} />
      <Route path="showtimes/:showtimeId/seats" element={<SeatPage />} />
      <Route element={<RequireAuth />}>
        <Route path="checkout" element={<CheckoutPage />} />
        <Route path="payment/result" element={<PaymentResultPage />} />
        <Route path="booking-success/:bookingId" element={<SuccessPage />} />
        <Route path="bookings" element={<HistoryPage />} />
        <Route path="account/password" element={<ChangePasswordPage />} />
      </Route>
      <Route path="*" element={<NotFoundPage />} />
    </Route>
    <Route path="login" element={<AuthPage mode="login" />} />
    <Route path="register" element={<AuthPage mode="register" />} />
  </Routes>
}
