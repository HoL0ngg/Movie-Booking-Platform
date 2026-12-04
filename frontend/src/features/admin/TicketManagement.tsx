import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useAdminAuth, useAdminProfile } from '../auth/AdminAuthContext'
import { bookingStatusLabels, dateTime, Empty, Modal, PageHeading, Status } from './AdminUI'
import { cinemaAdminApi } from './cinemaAdminApi'
import { movieAdminApi } from './movieAdminApi'
import { ticketAdminApi, ticketErrorMessage, type StaffTicket, type TicketCancelReason, type TicketStatus } from './ticketAdminApi'

const cancellationReasons: Record<TicketCancelReason, string> = {
  CUSTOMER_REQUEST: 'Khách hàng yêu cầu',
  CHECKOUT_ISSUE: 'Sự cố thanh toán',
  OTHER: 'Lý do khác',
}

function formatAmount(amountMinor: number, currency: string) {
  const format = new Intl.NumberFormat('vi-VN', { style: 'currency', currency })
  const decimals = format.resolvedOptions().maximumFractionDigits ?? 0
  return format.format(amountMinor / (10 ** decimals))
}

interface SelectedTicket {
  bookingId: string
  action: 'details' | 'cancel'
}

export function TicketManagement() {
  const token = useAdminAuth().session!.token
  const profile = useAdminProfile().data!
  const isAdmin = profile.roles.includes('ADMIN')
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState<TicketStatus | ''>('')
  const [selection, setSelection] = useState<SelectedTicket | null>(null)
  const [notice, setNotice] = useState('')
  const tickets = useQuery({
    queryKey: ['admin-tickets', profile.id, isAdmin, 'list', page, status],
    queryFn: ({ signal }) => ticketAdminApi.list(token, page, status, signal),
    staleTime: 0,
    gcTime: 0,
    retry: false,
  })
  const cinemas = useQuery({
    queryKey: ['cinema-admin', isAdmin ? 'list' : 'assigned-list'],
    queryFn: ({ signal }) => isAdmin
      ? cinemaAdminApi.list(token, signal)
      : cinemaAdminApi.managerCinema(token, signal).then(cinema => [cinema]),
    retry: false,
  })
  const movies = useQuery({
    queryKey: [isAdmin ? 'admin-movies' : 'published-movies', 'list'],
    queryFn: ({ signal }) => isAdmin ? movieAdminApi.list(token) : cinemaAdminApi.scheduleMovies(signal),
    retry: false,
  })
  const movieName = (id: string) => movies.data?.find(movie => movie.id === id)?.title ?? id
  const cinemaName = (id: string) => cinemas.data?.find(cinema => cinema.id === id)?.name ?? id
  const activeTicket = selection && tickets.isSuccess
    ? tickets.data.items.find(ticket => ticket.bookingId === selection.bookingId)
    : undefined

  return <>
    <PageHeading title="Quản lý vé" description={isAdmin
      ? 'Tra cứu đơn vé, xem thanh toán và xử lý đơn đang chờ.'
      : 'Tra cứu đơn vé của rạp được phân công.'} />
    <section className="admin-panel">
      <div className="admin-record-toolbar">
        <div className="admin-record-title"><h2>Danh sách đơn vé</h2></div>
        <div className="admin-filters">
          <select aria-label="Lọc trạng thái vé" value={status} onChange={event => {
            setStatus(event.currentTarget.value as TicketStatus | '')
            setPage(0)
            setNotice('')
          }}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(bookingStatusLabels).map(([value, label]) => <option value={value} key={value}>{label}</option>)}
          </select>
          <button className="admin-button" disabled={tickets.isFetching} onClick={() => void tickets.refetch()}>Tải lại</button>
        </div>
      </div>
      {notice && <p className="admin-form-note" role="status">{notice}</p>}
      {tickets.isPending && <p className="admin-empty" role="status">Đang tải đơn vé…</p>}
      {tickets.isError && <div className="admin-empty" role="alert"><p>{ticketErrorMessage(tickets.error, 'Không thể tải đơn vé. Vui lòng thử lại.')}</p></div>}
      {tickets.isSuccess && <>
        {tickets.data.items.length === 0 ? <Empty>Chưa có đơn vé phù hợp.</Empty> : <div className="admin-table-scroll">
          <table className="admin-table">
            <thead><tr><th>Mã đơn vé</th><th>Phim / Rạp</th><th>Suất chiếu</th><th>Ghế</th><th>Tổng tiền</th><th>Trạng thái vé</th><th>Thao tác</th></tr></thead>
            <tbody>{tickets.data.items.map(ticket => <tr key={ticket.bookingId}>
              <td><span className="admin-mono">{ticket.bookingId}</span><small className="admin-table-date">{dateTime(ticket.createdAt)}</small></td>
              <td><div className="admin-stacked-cell"><strong>{movieName(ticket.movieId)}</strong><small>{cinemaName(ticket.cinemaId)}</small></div></td>
              <td>{dateTime(ticket.showtimeStartsAt)}</td>
              <td>{ticket.seats.map(seat => seat.seatLabel).join(', ') || '—'}</td>
              <td className="admin-cell-strong">{formatAmount(ticket.amountMinor, ticket.currency)}</td>
              <td><Status value={ticket.status} /></td>
              <td><div className="admin-room-actions">
                <button className="admin-table-link" aria-label={`Chi tiết đơn ${ticket.bookingId}`} onClick={() => setSelection({ bookingId: ticket.bookingId, action: 'details' })}>Chi tiết</button>
                {isAdmin && ticket.status === 'PAYMENT_PENDING' && <button className="admin-button" aria-label={`Đổi trạng thái đơn ${ticket.bookingId}`} onClick={() => {
                  setNotice('')
                  setSelection({ bookingId: ticket.bookingId, action: 'cancel' })
                }}>Đổi trạng thái</button>}
              </div></td>
            </tr>)}</tbody>
          </table>
        </div>}
        <div className="admin-pagination">
          <span>Trang {page + 1}</span>
          <div>
            <button className="admin-button" disabled={page === 0 || tickets.isFetching} onClick={() => setPage(page - 1)}>Trước</button>
            <button className="admin-button" disabled={!tickets.data.hasNext || tickets.isFetching} onClick={() => setPage(page + 1)}>Sau</button>
          </div>
        </div>
      </>}
    </section>
    {selection?.action === 'details' && activeTicket && <TicketDetails
      ticket={activeTicket}
      movie={movieName(activeTicket.movieId)}
      cinema={cinemaName(activeTicket.cinemaId)}
      showPayment={isAdmin}
      onClose={() => setSelection(null)}
    />}
    {selection?.action === 'cancel' && isAdmin && activeTicket && <CancelTicket ticket={activeTicket}
      onClose={() => setSelection(null)}
      onCancelled={() => { setSelection(null); setNotice('Đã hủy đơn vé.') }}
    />}
  </>
}

function TicketDetails({ ticket, movie, cinema, showPayment, onClose }: { ticket: StaffTicket; movie: string; cinema: string; showPayment: boolean; onClose: () => void }) {
  return <Modal title="Chi tiết đơn vé" onClose={onClose}>
    <div className="admin-detail-body">
      <div className="admin-detail-summary"><strong>{formatAmount(ticket.amountMinor, ticket.currency)}</strong><Status value={ticket.status} /></div>
      <dl className="admin-detail-list">
        <div><dt>Mã đơn vé</dt><dd>{ticket.bookingId}</dd></div>
        <div><dt>Phim</dt><dd>{movie}</dd></div>
        <div><dt>Rạp chiếu</dt><dd>{cinema}</dd></div>
        <div><dt>Suất chiếu</dt><dd>{dateTime(ticket.showtimeStartsAt)}</dd></div>
        <div><dt>Ghế</dt><dd>{ticket.seats.map(seat => seat.seatLabel).join(', ') || '—'}</dd></div>
        <div><dt>Thời điểm tạo</dt><dd>{dateTime(ticket.createdAt)}</dd></div>
        {ticket.confirmedAt && <div><dt>Đã xác nhận lúc</dt><dd>{dateTime(ticket.confirmedAt)}</dd></div>}
      </dl>
      {showPayment && <TicketPayment bookingId={ticket.bookingId} />}
      <div className="admin-dialog-actions"><button className="admin-button" onClick={onClose}>Đóng chi tiết</button></div>
    </div>
  </Modal>
}

function TicketPayment({ bookingId }: { bookingId: string }) {
  const token = useAdminAuth().session!.token
  const profile = useAdminProfile().data!
  const payment = useQuery({
    queryKey: ['admin-tickets', profile.id, 'payment', bookingId],
    queryFn: ({ signal }) => ticketAdminApi.payment(token, bookingId, signal),
    staleTime: 0,
    gcTime: 0,
    retry: false,
  })
  return <section aria-label="Thanh toán">
    <h3>Thanh toán</h3>
    {payment.isPending && <p role="status">Đang tải thông tin thanh toán…</p>}
    {payment.isError && <><p className="admin-form-error" role="alert">{ticketErrorMessage(payment.error, 'Không thể tải thông tin thanh toán.')}</p><button className="admin-button" disabled={payment.isFetching} onClick={() => void payment.refetch()}>Tải lại thanh toán</button></>}
    {payment.isSuccess && (payment.data ? <dl className="admin-detail-list">
      <div><dt>Mã giao dịch</dt><dd>{payment.data.paymentId}</dd></div>
      <div><dt>Trạng thái</dt><dd><Status value={payment.data.status} /></dd></div>
      <div><dt>Số tiền</dt><dd>{formatAmount(payment.data.amountMinor, payment.data.currency)}</dd></div>
      <div><dt>Cập nhật lúc</dt><dd>{dateTime(payment.data.updatedAt)}</dd></div>
    </dl> : <p>Chưa có giao dịch thanh toán.</p>)}
  </section>
}

function CancelTicket({ ticket, onClose, onCancelled }: { ticket: StaffTicket; onClose: () => void; onCancelled: () => void }) {
  const token = useAdminAuth().session!.token
  const client = useQueryClient()
  const cancel = useMutation({
    mutationFn: (reason: TicketCancelReason) => ticketAdminApi.cancel(token, ticket.bookingId, reason),
    retry: false,
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: ['admin-tickets'] })
      onCancelled()
    },
  })
  const close = () => { if (!cancel.isPending) onClose() }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (cancel.isPending || ticket.status !== 'PAYMENT_PENDING') return
    const reason = new FormData(event.currentTarget).get('reason')
    if (typeof reason === 'string' && Object.hasOwn(cancellationReasons, reason)) {
      cancel.mutate(reason as TicketCancelReason)
    }
  }

  return <Modal title="Đổi trạng thái vé" onClose={close}>
    <form className="admin-form" onSubmit={submit} aria-busy={cancel.isPending}>
      <p>Đơn <strong>{ticket.bookingId}</strong> sẽ chuyển sang <strong>Đã hủy</strong>.</p>
      <p className="admin-form-note">Giao dịch đang xử lý vẫn có thể hoàn tất. Khoản thanh toán thành công được xác minh sau khi hủy sẽ đi vào quy trình hoàn tiền.</p>
      <label>Lý do hủy<select name="reason" required defaultValue="" disabled={cancel.isPending}>
        <option value="" disabled>Chọn lý do</option>
        {Object.entries(cancellationReasons).map(([value, label]) => <option value={value} key={value}>{label}</option>)}
      </select></label>
      {cancel.error && <p className="admin-form-error" role="alert">{ticketErrorMessage(cancel.error, 'Không thể xác nhận kết quả hủy. Tải lại danh sách để kiểm tra trạng thái trước khi thử lại.')}</p>}
      {ticket.status !== 'PAYMENT_PENDING' && <p className="admin-form-error" role="alert">Đơn đã đổi trạng thái.</p>}
      <div className="admin-dialog-actions">
        <button className="admin-button" type="button" disabled={cancel.isPending} onClick={close}>Quay lại</button>
        <button className="admin-button primary" type="submit" disabled={cancel.isPending || ticket.status !== 'PAYMENT_PENDING'}>{cancel.isPending ? 'Đang hủy…' : 'Xác nhận hủy vé'}</button>
      </div>
    </form>
  </Modal>
}
