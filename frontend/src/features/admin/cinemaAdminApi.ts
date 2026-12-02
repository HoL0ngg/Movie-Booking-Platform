import { HttpApiError } from '../../shared/apiClient'
import type { Auditorium } from '../../shared/contracts'
import type { PhysicalSeat } from './seatLayout'

const baseUrl = (import.meta.env.VITE_API_BASE_URL ?? '/api/v1').replace(/\/$/, '')

export type ShowtimeStatus = 'DRAFT' | 'PUBLISHED' | 'CANCELLED'
export interface CinemaInput { name: string; address: string; city: string; timezone: string }
export interface AdminCinema extends CinemaInput { id: string }
export interface CinemaManagerAccount { id: string; email: string }
export interface CinemaManagerAssignment { cinemaId: string; userId: string; assignedAt: string }
export interface ScheduleMovie { id: string; title: string; status: string }
export interface ShowtimeDto {
  id: string; movieId: string; cinemaId: string; auditoriumId: string
  startsAt: string; endsAt: string; salesCloseAt: string
  price: { amountMinor: number; currency: string }; status: ShowtimeStatus
}

export function cinemaErrorMessage(error: unknown): string {
  if (error instanceof HttpApiError) {
    const known: Record<string, string> = {
      LAYOUT_LOCKED: 'Phòng đã có lịch chiếu. Sơ đồ ghế chỉ được xem; tạo phòng mới nếu cần sơ đồ khác.',
      SHOWTIME_OVERLAP: 'Phòng chiếu đã có suất được phát hành trùng giờ.',
      ROOM_NAME_EXISTS: 'Tên phòng đã tồn tại trong rạp này.',
      INVALID_STATE: 'Trạng thái đã thay đổi. Tải lại danh sách trước khi thử lại.',
    }
    const message = error.status === 401 ? 'Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.'
      : error.status === 403 ? 'Bạn không có quyền quản lý dữ liệu này.'
      : error.status === 404 ? 'Không tìm thấy rạp, phòng, phim hoặc suất chiếu. Hãy tải lại danh sách.'
      : known[error.code] ?? (error.status === 400 ? 'Dữ liệu không hợp lệ. Kiểm tra các trường đã nhập.' : error.message)
    return `${message}${error.traceId ? ` (Mã tra cứu: ${error.traceId})` : ''}`
  }
  return 'Không thể kết nối dịch vụ. Hãy tải lại danh sách trước khi thử lưu lại.'
}
export interface CreateShowtimeInput { auditoriumId: string; movieId: string; startsAt: string; endsAt: string; salesCloseAt: string; priceMinor: number; currency: string }

async function call<T>(path: string, init: RequestInit = {}, token?: string): Promise<T> {
  const response = await fetch(`${baseUrl}${path}`, {
    ...init, credentials: 'omit', signal: init.signal ? AbortSignal.any([init.signal, AbortSignal.timeout(10_000)]) : AbortSignal.timeout(10_000),
    headers: { Accept: 'application/json', ...(init.body ? { 'Content-Type': 'application/json' } : {}), ...(token ? { Authorization: `Bearer ${token}` } : {}) },
  })
  if (!response.ok) {
    const e = await response.json().catch(() => ({})) as { code?: string; message?: string; traceId?: string }
    throw new HttpApiError(e.code ?? 'HTTP_ERROR', e.message ?? 'Có lỗi xảy ra.', e.traceId ?? response.headers.get('X-Trace-Id') ?? '', response.status)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

export const cinemaAdminApi = {
  list: (token: string, signal?: AbortSignal) => call<AdminCinema[]>('/admin/cinemas', { signal }, token),
  managerCinema: (token: string, signal?: AbortSignal) => call<AdminCinema>('/manager/cinema', { signal }, token),
  scheduleMovies: (signal?: AbortSignal) => call<ScheduleMovie[]>('/movies', { signal }),
  updateManagerCinema: (token: string, input: CinemaInput) => call<AdminCinema>('/manager/cinema', { method: 'PUT', body: JSON.stringify(input) }, token),
  managerAccounts: (token: string, signal?: AbortSignal) => call<CinemaManagerAccount[]>('/admin/cinema-manager-accounts', { signal }, token),
  managerAssignments: (token: string, signal?: AbortSignal) => call<CinemaManagerAssignment[]>('/admin/cinema-manager-assignments', { signal }, token),
  createManager: (token: string, input: { email: string; temporaryPassword: string }) => call<CinemaManagerAccount>('/admin/cinema-manager-accounts', { method: 'POST', body: JSON.stringify(input) }, token),
  assignManager: (token: string, userId: string, cinemaId: string) => call<CinemaManagerAssignment>('/admin/cinema-manager-assignments', { method: 'POST', body: JSON.stringify({ userId, cinemaId }) }, token),
  unassignManager: (token: string, userId: string) => call<void>(`/admin/cinema-manager-assignments/${encodeURIComponent(userId)}`, { method: 'DELETE' }, token),
  saveCinema: (token: string, input: CinemaInput, id?: string) => call<AdminCinema>(`/admin/cinemas${id ? `/${encodeURIComponent(id)}` : ''}`, { method: id ? 'PUT' : 'POST', body: JSON.stringify(input) }, token),
  saveManagerCinema: (token: string, input: CinemaInput, id?: string) => id ? call<AdminCinema>('/manager/cinema', { method: 'PUT', body: JSON.stringify(input) }, token) : Promise.reject(new Error('CINEMA_ID_REQUIRED')),
  rooms: (token: string, cinemaId: string, signal?: AbortSignal, manager = false) => call<Auditorium[]>(manager ? '/manager/cinema/auditoriums' : `/admin/cinemas/${encodeURIComponent(cinemaId)}/auditoriums`, { signal }, token),
  saveRoom: (token: string, cinemaId: string, name: string, id?: string, manager = false) => call<Auditorium>(manager ? (id ? `/manager/cinema/auditoriums/${encodeURIComponent(id)}` : '/manager/cinema/auditoriums') : (id ? `/admin/auditoriums/${encodeURIComponent(id)}` : `/admin/cinemas/${encodeURIComponent(cinemaId)}/auditoriums`), { method: id ? 'PUT' : 'POST', body: JSON.stringify({ name }) }, token),
  seats: async (token: string, roomId: string, signal?: AbortSignal, manager = false) => (await call<PhysicalSeat[]>(manager ? `/manager/cinema/auditoriums/${encodeURIComponent(roomId)}/seats` : `/admin/auditoriums/${encodeURIComponent(roomId)}/seats`, { signal }, token)).map(seat => ({ ...seat, pairedSeatId: seat.pairedSeatId ?? undefined })),
  saveSeats: (token: string, input: { auditoriumId: string; seats: PhysicalSeat[] }, manager = false) => call<PhysicalSeat[]>(manager ? `/manager/cinema/auditoriums/${encodeURIComponent(input.auditoriumId)}/seats` : `/admin/auditoriums/${encodeURIComponent(input.auditoriumId)}/seats`, { method: 'PUT', body: JSON.stringify({ seats: input.seats }) }, token),
  showtimes: (token: string, cinemaId: string, signal?: AbortSignal) => call<ShowtimeDto[]>(`/admin/showtimes${cinemaId ? `?cinemaId=${encodeURIComponent(cinemaId)}` : ''}`, { signal }, token),
  update: (token: string, id: string, input: CreateShowtimeInput) => call<ShowtimeDto>(`/admin/showtimes/${encodeURIComponent(id)}`, { method: 'PUT', body: JSON.stringify(input) }, token),
  create: (token: string, input: CreateShowtimeInput) => call<ShowtimeDto>('/showtimes', { method: 'POST', body: JSON.stringify(input) }, token),
  publish: (token: string, id: string) => call<ShowtimeDto>(`/showtimes/${id}/publish`, { method: 'POST' }, token),
  cancel: (token: string, id: string, reasonCode: string) => call<ShowtimeDto>(`/showtimes/${id}/cancel`, { method: 'POST', body: JSON.stringify({ reasonCode }) }, token),
}
