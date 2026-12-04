import { expect, test } from '@playwright/test'
import { mockAdminAuth, signInAdmin } from './admin-auth-fixture'
import type { StaffTicket } from '../src/features/admin/ticketAdminApi'

const cinema = { id: 'cinema-test', name: 'Rạp Cinema Test', address: 'Địa chỉ thử nghiệm', city: 'Hà Nội', timezone: 'Asia/Ho_Chi_Minh' }
const movie = { id: 'movie-test', title: 'Phim thử nghiệm', status: 'PUBLISHED' }
const pending: StaffTicket = {
  bookingId: 'order-pending',
  showtimeId: 'slot-test',
  movieId: movie.id,
  cinemaId: cinema.id,
  status: 'PAYMENT_PENDING',
  amountMinor: 85000,
  currency: 'VND',
  createdAt: '2026-11-30T10:00:00Z',
  confirmedAt: null,
  showtimeStartsAt: '2026-12-12T13:00:00Z',
  seats: [{ seatId: 'seat-test', seatLabel: 'B4', priceMinor: 85000 }],
}
const confirmed: StaffTicket = { ...pending, bookingId: 'order-confirmed', status: 'CONFIRMED', confirmedAt: '2026-11-30T10:02:00Z' }

test('Admin sees the payment result and can change a pending order to cancelled', async ({ page }) => {
  await mockAdminAuth(page)
  await page.addInitScript(() => localStorage.setItem('cinemat.admin-demo.v1', '{broken'))
  await page.route('**/api/v1/admin/cinemas', route => route.fulfill({ json: [cinema] }))
  await page.route('**/api/v1/admin/movies', route => route.fulfill({ json: [movie] }))
  let pendingStatus = pending.status
  const cancellationBodies: unknown[] = []
  await page.route('**/api/v1/admin/bookings?*', route => {
    expect(route.request().headers().authorization).toBe('Bearer test-only-admin-token')
    const params = new URL(route.request().url()).searchParams
    const status = params.get('status')
    const currentPage = Number(params.get('page'))
    expect(params.get('size')).toBe('20')
    const items: StaffTicket[] = [{ ...pending, status: pendingStatus }, confirmed]
    return route.fulfill({ json: { items: items.filter(item => !status || item.status === status), page: currentPage, hasNext: false } })
  })
  await page.route('**/api/v1/admin/bookings/order-pending/cancel', async route => {
    expect(route.request().method()).toBe('POST')
    expect(route.request().headers().authorization).toBe('Bearer test-only-admin-token')
    cancellationBodies.push(route.request().postDataJSON())
    pendingStatus = 'CANCELLED'
    await route.fulfill({ status: 204 })
  })
  await page.route('**/api/v1/admin/payments/by-booking/order-pending', route => {
    expect(route.request().headers().authorization).toBe('Bearer test-only-admin-token')
    return route.fulfill({ json: { paymentId: 'payment-test', bookingId: pending.bookingId, status: 'PROVIDER_PENDING', amountMinor: 85000, currency: 'VND', createdAt: pending.createdAt, updatedAt: pending.createdAt } })
  })
  await page.goto('/admin/payments')
  await signInAdmin(page)
  await expect(page).toHaveURL('/admin/tickets')
  const nav = page.getByRole('navigation', { name: 'Điều hướng quản trị' })
  await expect(nav.getByRole('link', { name: 'Quản lý vé' })).toBeVisible()
  await expect(nav.getByRole('link', { name: /^(Phát hành suất|Đặt vé|Thanh toán)$/ })).toHaveCount(0)
  await expect(page.getByRole('heading', { name: 'Quản lý vé', exact: true })).toBeVisible()

  await page.getByRole('button', { name: 'Chi tiết đơn order-pending' }).click()
  const details = page.getByRole('dialog', { name: 'Chi tiết đơn vé' })
  await expect(details.getByText('Chờ cổng thanh toán')).toBeVisible()
  await expect(details.getByText('payment-test')).toBeVisible()
  await expect(details.getByText(movie.title)).toBeVisible()
  await expect(details.getByText(cinema.name)).toBeVisible()
  await details.getByRole('button', { name: 'Đóng chi tiết' }).click()

  await expect(page.getByRole('button', { name: 'Đổi trạng thái đơn order-confirmed' })).toHaveCount(0)
  await page.getByRole('button', { name: 'Đổi trạng thái đơn order-pending' }).click()
  const dialog = page.getByRole('dialog', { name: 'Đổi trạng thái vé' })
  await dialog.getByLabel('Lý do hủy').selectOption('CHECKOUT_ISSUE')
  expect(cancellationBodies).toEqual([])
  await dialog.getByRole('button', { name: 'Xác nhận hủy vé' }).click()
  await expect(dialog).not.toBeVisible()
  await expect(page.getByText('Đã hủy đơn vé.')).toBeVisible()
  await expect(page.getByRole('row', { name: /order-pending/ }).getByText('Đã hủy', { exact: true })).toBeVisible()
  expect(cancellationBodies).toEqual([{ reason: 'CHECKOUT_ISSUE' }])

  await page.getByLabel('Lọc trạng thái vé').selectOption('CONFIRMED')
  await expect(page.getByRole('row', { name: /order-confirmed/ })).toBeVisible()
  await expect(page.getByRole('row', { name: /order-pending/ })).toHaveCount(0)
})

test('Cinema Manager sees assigned cinema orders and no payment details or status changes', async ({ page }) => {
  await mockAdminAuth(page, ['CINEMA_MANAGER'])
  await page.route('**/api/v1/manager/cinema', route => {
    expect(route.request().headers().authorization).toBe('Bearer test-only-admin-token')
    return route.fulfill({ json: cinema })
  })
  await page.route('**/api/v1/movies', route => route.fulfill({ json: [{ ...movie, status: 'NOW_SHOWING' }] }))
  const staffRequests: string[] = []
  await page.route('**/api/v1/admin/**', route => {
    const request = route.request()
    const url = new URL(request.url())
    staffRequests.push(`${request.method()} ${url.pathname}`)
    expect(request.headers().authorization).toBe('Bearer test-only-admin-token')
    const isTicketList = request.method() === 'GET' && url.pathname === '/api/v1/admin/bookings'
    return isTicketList ? route.fulfill({ json: { items: [pending], page: 0, hasNext: false } })
      : route.fulfill({ status: 403, json: { code: 'FORBIDDEN' } })
  })
  await page.goto('/admin/tickets')
  await signInAdmin(page)
  await expect(page).toHaveURL('/admin/tickets')
  await expect(page.getByRole('link', { name: 'Quản lý vé', exact: true })).toBeVisible()
  await expect(page.getByText(cinema.name)).toBeVisible()
  await expect(page.getByRole('button', { name: /Đổi trạng thái/ })).toHaveCount(0)
  await page.getByRole('button', { name: 'Chi tiết đơn order-pending' }).click()
  const dialog = page.getByRole('dialog', { name: 'Chi tiết đơn vé' })
  await expect(dialog.getByText(movie.title)).toBeVisible()
  await expect(dialog.getByRole('region', { name: 'Thanh toán' })).toHaveCount(0)
  expect(new Set(staffRequests)).toEqual(new Set(['GET /api/v1/admin/bookings']))
})
