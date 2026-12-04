import { HttpApiError } from '../../shared/apiClient'

const baseUrl = (import.meta.env.VITE_API_BASE_URL ?? '/api/v1').replace(/\/$/, '')

export type TicketStatus = 'PAYMENT_PENDING' | 'CONFIRMED' | 'CANCELLED' | 'REFUND_PENDING' | 'REFUNDED'
export type TicketCancelReason = 'CUSTOMER_REQUEST' | 'CHECKOUT_ISSUE' | 'OTHER'

export interface StaffTicket {
  bookingId: string
  showtimeId: string
  movieId: string
  cinemaId: string
  status: TicketStatus
  amountMinor: number
  currency: string
  createdAt: string
  confirmedAt: string | null
  showtimeStartsAt: string
  seats: { seatId: string; seatLabel: string; priceMinor: number }[]
}

interface StaffTicketPage {
  items: StaffTicket[]
  page: number
  hasNext: boolean
}

interface StaffPayment {
  paymentId: string
  status: string
  amountMinor: number
  currency: string
  updatedAt: string
}

async function call(token: string, path: string, init: RequestInit = {}) {
  const timeout = AbortSignal.timeout(10_000)
  const response = await fetch(`${baseUrl}/admin${path}`, {
    ...init,
    cache: 'no-store',
    credentials: 'omit',
    signal: init.signal ? AbortSignal.any([init.signal, timeout]) : timeout,
    headers: {
      Accept: 'application/json',
      Authorization: `Bearer ${token}`,
      ...(init.body ? { 'Content-Type': 'application/json' } : {}),
    },
  })
  if (!response.ok) {
    const error = await response.json().catch(() => ({})) as { code?: string; traceId?: string }
    throw new HttpApiError(error.code ?? 'HTTP_ERROR', '', error.traceId ?? response.headers.get('X-Trace-Id') ?? '', response.status)
  }
  return response
}

export const ticketAdminApi = {
  async list(token: string, page: number, status: TicketStatus | '', signal: AbortSignal) {
    const params = new URLSearchParams({ page: String(page), size: '20' })
    if (status) params.set('status', status)
    const response = await call(token, `/bookings?${params}`, { signal })
    return response.json() as Promise<StaffTicketPage>
  },
  async payment(token: string, bookingId: string, signal: AbortSignal): Promise<StaffPayment | null> {
    try {
      const response = await call(token, `/payments/by-booking/${encodeURIComponent(bookingId)}`, { signal })
      return response.json() as Promise<StaffPayment>
    } catch (error) {
      if (error instanceof HttpApiError && error.status === 404 && error.code === 'PAYMENT_NOT_FOUND') return null
      throw error
    }
  },
  async cancel(token: string, bookingId: string, reason: TicketCancelReason) {
    await call(token, `/bookings/${encodeURIComponent(bookingId)}/cancel`, {
      method: 'POST',
      body: JSON.stringify({ reason }),
    })
  },
}

export function ticketErrorMessage(error: unknown, fallback: string) {
  if (!(error instanceof HttpApiError)) return fallback
  const messages: Record<number, string> = {
    400: 'Yêu cầu không hợp lệ. Kiểm tra thông tin đã nhập.',
    401: 'Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.',
    403: 'Tài khoản không có quyền thực hiện thao tác này.',
    404: 'Không tìm thấy dữ liệu.',
    409: 'Đơn đã thay đổi trạng thái. Đóng cửa sổ và tải lại danh sách.',
  }
  const message = messages[error.status] ?? fallback
  return error.traceId ? `${message} (Mã tra cứu: ${error.traceId})` : message
}
