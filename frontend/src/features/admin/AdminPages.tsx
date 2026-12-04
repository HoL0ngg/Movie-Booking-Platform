import { Link, useOutletContext } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import type { AdminData } from './adminService'
import { dateTime, Empty, Icon, money, PageHeading, Status } from './AdminUI'
import { useAdminAuth, useAdminProfile } from '../auth/AdminAuthContext'
import { cinemaAdminApi } from './cinemaAdminApi'
import { CinemaLoadError } from './CinemaLoadError'

export function AdminOverview() {
  const profile = useAdminProfile().data
  if (profile?.roles.includes('CINEMA_MANAGER') && !profile.roles.includes('ADMIN')) return <CinemaManagerOverview />
  return <AdminOverviewContent />
}

function AdminOverviewContent() {
  const data = useOutletContext<AdminData>()
  const succeeded = data.payments.filter(item => item.status === 'SUCCEEDED')
  const revenue = succeeded.reduce((total, item) => total + item.amount.amountMinor, 0)
  const failed = data.payments.filter(item => item.status === 'FAILED').length
  const days = Array.from({ length: 7 }, (_, index) => { const day = new Date(); day.setDate(day.getDate() - 6 + index); return day })
  const daily = days.map(day => succeeded.filter(item => new Date(item.createdAt).toDateString() === day.toDateString()).reduce((sum, item) => sum + item.amount.amountMinor, 0))
  const maximum = Math.max(...daily, 1)
  const topMovies = data.movies.map(movie => ({ movie, tickets: data.bookings.filter(item => item.movie.id === movie.id && item.status === 'CONFIRMED').reduce((sum, item) => sum + item.items.length, 0) })).sort((a, b) => b.tickets - a.tickets).slice(0, 3)
  return <>
    <PageHeading title="Tổng quan vận hành" description="Dữ liệu demo · Tổng quan minh họa, chưa đồng bộ với hệ thống."><Link className="admin-button" to="/admin/showtimes"><Icon name="showtimes" />Xem lịch chiếu</Link><Link className="admin-button primary" to="/admin/movies"><Icon name="plus" />Quản lý phim</Link></PageHeading>
    <div className="admin-metrics">
      <Metric label="Doanh thu demo" value={money(revenue)} note="Từ các giao dịch thành công" icon="payments" />
      <Metric label="Đơn đặt vé" value={String(data.bookings.length)} note={`${data.bookings.filter(item => item.status === 'CONFIRMED').length} đơn đã xác nhận`} icon="bookings" />
      <Metric label="Phim đang chiếu" value={String(data.movies.filter(item => item.status === 'NOW_SHOWING').length).padStart(2, '0')} note={`${data.movies.length} phim trong danh mục`} icon="movies" />
      <Metric label="Rạp chiếu phim" value={String(data.cinemas.length).padStart(2, '0')} note={`${data.auditoriums.length} phòng chiếu trong hệ thống`} icon="cinemas" />
    </div>
    <div className="admin-overview-grid">
      <section className="admin-panel"><div className="admin-panel-heading"><div><h2>Doanh thu theo ngày</h2><p>Giao dịch demo thành công trong 7 ngày gần nhất</p></div><span className="admin-tag">7 ngày</span></div><div className="admin-chart-total">{money(daily.reduce((sum, amount) => sum + amount, 0))}<span>Tổng doanh thu trong kỳ</span></div><div className="admin-chart" role="img" aria-label={days.map((day, index) => `${day.toLocaleDateString('vi-VN')}: ${money(daily[index])}`).join('; ')}><div className="admin-chart-grid"><span>{money(maximum)}</span><span>{money(maximum / 2)}</span><span>0 ₫</span></div><div className="admin-chart-bars">{days.map((day, index) => <div className="admin-chart-column" key={index}><div className="admin-chart-bar-track"><div className={`admin-chart-bar ${index === 6 ? 'current' : ''}`} style={{ height: `${daily[index] / maximum * 100}%` }} title={money(daily[index])} /></div><span>{day.toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit' })}</span></div>)}</div></div><div className="admin-chart-legend"><span />Thanh toán thành công · VND</div></section>
      <section className="admin-panel"><div className="admin-panel-heading"><div><h2>Phim nổi bật</h2><p>Theo số vé đã xác nhận trong dữ liệu demo</p></div><Icon name="movies" /></div><div className="admin-top-movies">{topMovies.map(({ movie, tickets }, index) => <div className="admin-top-movie" key={movie.id}><span className="admin-rank">0{index + 1}</span><div className="admin-film-mark"><Icon name="movies" /></div><div><strong>{movie.title}</strong><small>{movie.genres[0]}</small></div><span className="admin-ticket-count">{tickets}<small>vé</small></span></div>)}</div><div className="admin-insight"><Icon name="payments" /><div><strong>{failed} giao dịch cần theo dõi</strong><p>Các giao dịch demo ghi nhận thất bại.</p></div></div></section>
    </div>
    <section className="admin-panel"><div className="admin-panel-heading"><div><h2>Giao dịch demo gần đây</h2><p>Theo dõi tình trạng thanh toán của từng đơn</p></div><Link className="admin-text-link" to="/admin/tickets">Mở Quản lý vé <Icon name="arrow" /></Link></div><div className="admin-table-scroll"><table className="admin-table"><thead><tr><th>Mã giao dịch</th><th>Đơn đặt vé</th><th>Phương thức</th><th>Thời gian</th><th>Số tiền</th><th>Trạng thái</th></tr></thead><tbody>{[...data.payments].sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt)).slice(0, 5).map(item => <tr key={item.id}><td><span className="admin-mono">{item.reference}</span></td><td>{data.bookings.find(booking => booking.id === item.bookingId)?.bookingCode}</td><td>{item.method}</td><td className="admin-cell-muted">{dateTime(item.createdAt)}</td><td className="admin-cell-strong">{money(item.amount.amountMinor)}</td><td><Status value={item.status} /></td></tr>)}</tbody></table></div></section>
  </>
}

function CinemaManagerOverview() {
  const token = useAdminAuth().session!.token
  const cinema = useQuery({ queryKey: ['cinema-admin', 'assigned'], queryFn: ({ signal }) => cinemaAdminApi.managerCinema(token, signal), retry: false })
  const showtimes = useQuery({ queryKey: ['cinema-admin', 'manager-overview-showtimes'], queryFn: ({ signal }) => cinemaAdminApi.showtimes(token, cinema.data!.id, signal), enabled: !!cinema.data, retry: false })
  const rooms = useQuery({ queryKey: ['cinema-admin', cinema.data?.id, 'rooms'], queryFn: ({ signal }) => cinemaAdminApi.rooms(token, cinema.data!.id, signal, true), enabled: !!cinema.data, retry: false })
  const error = cinema.error ?? showtimes.error ?? rooms.error
  const now = Date.now()
  const upcoming = (showtimes.data ?? []).filter(item => item.status === 'PUBLISHED' && Date.parse(item.startsAt) >= now)
    .sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt))
  if (error) return <><PageHeading title="Tổng quan rạp" description="Tình hình vận hành của rạp được phân công." /><CinemaLoadError error={error} retry={() => { void cinema.refetch(); void showtimes.refetch(); void rooms.refetch() }} /></>
  if (!cinema.data || showtimes.isPending || rooms.isPending) return <div className="admin-empty" role="status">Đang tải thông tin rạp…</div>
  return <>
    <PageHeading title="Tổng quan rạp" description={`${cinema.data.name} · ${cinema.data.city}`}>
      <Link className="admin-button" to="/admin/cinemas"><Icon name="cinemas" />Thông tin rạp</Link>
      <Link className="admin-button primary" to={`/admin/showtimes?cinemaId=${encodeURIComponent(cinema.data.id)}`}><Icon name="showtimes" />Quản lý lịch chiếu</Link>
    </PageHeading>
    <div className="admin-metrics">
      <Metric label="Suất chiếu sắp tới" value={String(upcoming.length)} note="Đã phát hành, theo giờ bắt đầu" icon="showtimes" />
      <Metric label="Suất nháp" value={String(showtimes.data?.filter(item => item.status === 'DRAFT').length ?? 0)} note="Cần kiểm tra hoặc phát hành" icon="bookings" />
      <Metric label="Phòng chiếu" value={String(rooms.data?.length ?? 0)} note="Thuộc rạp được phân công" icon="cinemas" />
      <Metric label="Thông tin rạp" value={cinema.data.timezone} note={cinema.data.address} icon="cinemas" />
    </div>
    <section className="admin-panel"><div className="admin-panel-heading"><div><h2>Lịch chiếu sắp tới</h2><p>Các suất đã phát hành tại {cinema.data.name}</p></div><Link className="admin-text-link" to={`/admin/showtimes?cinemaId=${encodeURIComponent(cinema.data.id)}`}>Mở lịch chiếu <Icon name="arrow" /></Link></div>
      {!upcoming.length ? <Empty>Chưa có suất chiếu đã phát hành sắp tới.</Empty> : <div className="admin-table-scroll"><table className="admin-table"><thead><tr><th>Bắt đầu</th><th>Phòng</th><th>Giá vé</th><th>Trạng thái</th></tr></thead><tbody>{upcoming.slice(0, 6).map(item => <tr key={item.id}><td>{dateTime(item.startsAt)}</td><td>{rooms.data?.find(room => room.id === item.auditoriumId)?.name ?? '—'}</td><td>{money(item.price.amountMinor)}{item.price.currency !== 'VND' && ` (${item.price.currency})`}</td><td><Status value={item.status} /></td></tr>)}</tbody></table></div>}
    </section>
  </>
}
function Metric({ label, value, note, icon }: { label: string; value: string; note: string; icon: 'payments' | 'bookings' | 'movies' | 'cinemas' | 'showtimes' }) { return <section className="admin-metric"><div><span>{label}</span><Icon name={icon} /></div><strong>{value}</strong><p>{note}</p></section> }
