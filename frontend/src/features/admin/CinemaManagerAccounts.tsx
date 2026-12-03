import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useAdminAuth } from '../auth/AdminAuthContext'
import { cinemaAdminApi, cinemaErrorMessage, type CinemaManagerAccount } from './cinemaAdminApi'
import { CinemaLoadError } from './CinemaLoadError'
import { Empty, Icon, PageHeading } from './AdminUI'

export function CinemaManagerAccounts() {
  const token = useAdminAuth().session!.token
  const client = useQueryClient()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [cinemaId, setCinemaId] = useState('')
  const [cinemaSelection, setCinemaSelection] = useState<Record<string, string>>({})
  const [created, setCreated] = useState<CinemaManagerAccount | null>(null)
  const [oneTimeCredential, setOneTimeCredential] = useState<{ email: string; password: string } | null>(null)
  const accounts = useQuery({ queryKey: ['cinema-manager-accounts'], queryFn: ({ signal }) => cinemaAdminApi.managerAccounts(token, signal), retry: false })
  const assignments = useQuery({ queryKey: ['cinema-manager-assignments'], queryFn: ({ signal }) => cinemaAdminApi.managerAssignments(token, signal), retry: false })
  const cinemas = useQuery({ queryKey: ['cinema-admin', 'list'], queryFn: ({ signal }) => cinemaAdminApi.list(token, signal), retry: false })
  const refresh = async () => {
    await client.invalidateQueries({ queryKey: ['cinema-manager-accounts'] })
    await client.invalidateQueries({ queryKey: ['cinema-manager-assignments'] })
  }
  const assign = useMutation({ mutationFn: (input: { userId: string; cinemaId: string }) => cinemaAdminApi.assignManager(token, input.userId, input.cinemaId), retry: false, onSuccess: async (_, input) => { if (created?.id === input.userId) { setOneTimeCredential({ email: created.email, password }); setPassword('') }; setCreated(null); await refresh() } })
  const create = useMutation({ mutationFn: async (input: { email: string; temporaryPassword: string; cinemaId: string }) => {
    const account = await cinemaAdminApi.createManager(token, { email: input.email, temporaryPassword: input.temporaryPassword })
    setCreated(account)
    return cinemaAdminApi.assignManager(token, account.id, input.cinemaId)
  }, retry: false, onSuccess: async (_, input) => { setOneTimeCredential({ email: input.email, password: input.temporaryPassword }); setEmail(''); setPassword(''); setCinemaId(''); setCreated(null); await refresh() }, onError: async () => { await client.invalidateQueries({ queryKey: ['cinema-manager-accounts'] }) } })
  const unassign = useMutation({ mutationFn: (userId: string) => cinemaAdminApi.unassignManager(token, userId), retry: false, onSuccess: refresh })
  const error = accounts.error ?? assignments.error ?? cinemas.error
  const assignmentByUser = new Map((assignments.data ?? []).map(item => [item.userId, item]))
  const cinemaById = new Map((cinemas.data ?? []).map(item => [item.id, item]))

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!create.isPending && cinemaId) create.mutate({ email: email.trim(), temporaryPassword: password, cinemaId })
  }

  return <>
    <PageHeading title="Tài khoản quản lý rạp" description="Tạo tài khoản và gán mỗi Cinema Manager cho một rạp." />
    <section className="admin-panel">
      <div className="admin-panel-heading"><div><h2>Tạo và phân công</h2><p>Mật khẩu tạm thời cần được chuyển an toàn cho người quản lý.</p></div><Icon name="users" /></div>
      <form className="admin-form admin-manager-create" onSubmit={submit}>
        <label>Email<input type="email" required maxLength={254} autoComplete="off" value={email} onChange={event => setEmail(event.target.value)} /></label>
        <label>Mật khẩu tạm thời<input type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={password} onChange={event => setPassword(event.target.value)} /></label>
        <label>Rạp<select required value={cinemaId} onChange={event => setCinemaId(event.target.value)}><option value="">Chọn rạp</option>{cinemas.data?.map(cinema => <option key={cinema.id} value={cinema.id}>{cinema.name} · {cinema.city}</option>)}</select></label>
        <button className="admin-button primary" disabled={create.isPending || cinemas.isPending || !cinemas.data?.length}><Icon name="plus" />{create.isPending ? 'Đang tạo…' : 'Tạo tài khoản và gán rạp'}</button>
      </form>
      {create.isError && <p className="admin-form-error" role="alert">{created ? 'Tài khoản đã được tạo nhưng chưa gán rạp. Chọn rạp để hoàn tất.' : `Không thể hoàn thành. Tải lại danh sách trước khi thử tạo lại. ${cinemaErrorMessage(create.error)}`}</p>}
      {created && <div className="admin-manager-retry"><p role="status">Tài khoản {created.email} đã tạo, chưa có quyền vào workspace đến khi được gán rạp.</p><label>Rạp<select value={cinemaId} onChange={event => setCinemaId(event.target.value)}><option value="">Chọn rạp</option>{cinemas.data?.map(cinema => <option key={cinema.id} value={cinema.id}>{cinema.name} · {cinema.city}</option>)}</select></label><button className="admin-button primary" disabled={assign.isPending || !cinemaId} onClick={() => assign.mutate({ userId: created.id, cinemaId })}>{assign.isPending ? 'Đang gán…' : 'Hoàn tất phân công'}</button>{assign.isError && <p className="admin-form-error" role="alert">{cinemaErrorMessage(assign.error)}</p>}</div>}
      {oneTimeCredential && <div className="admin-manager-retry" role="status"><p>Tài khoản đã được phân công. Chuyển mật khẩu tạm thời này cho {oneTimeCredential.email}; mật khẩu chỉ hiển thị trong phiên trang hiện tại.</p><label>Mật khẩu tạm thời<input readOnly type="text" value={oneTimeCredential.password} /></label><button className="admin-button" onClick={() => void navigator.clipboard?.writeText(oneTimeCredential.password)}>Sao chép mật khẩu</button><button className="admin-table-link" onClick={() => setOneTimeCredential(null)}>Ẩn</button></div>}
      {error && <CinemaLoadError error={error} retry={() => { void accounts.refetch(); void assignments.refetch(); void cinemas.refetch() }} />}
    </section>
    <section className="admin-panel">
      <div className="admin-panel-heading"><div><h2>Quản lý rạp hiện tại</h2><p>{accounts.data?.length ?? 0} tài khoản Cinema Manager</p></div></div>
      {accounts.isPending || assignments.isPending ? <p className="admin-empty" role="status">Đang tải tài khoản…</p> : error ? null : !accounts.data?.length ? <Empty>Chưa có tài khoản Cinema Manager.</Empty> : <div className="admin-table-scroll"><table className="admin-table"><thead><tr><th>Email</th><th>Rạp được gán</th><th>Ngày gán</th><th>Phân công</th></tr></thead><tbody>{accounts.data.map(account => {
        const assignment = assignmentByUser.get(account.id)
        const cinema = assignment ? cinemaById.get(assignment.cinemaId) : undefined
        return <tr key={account.id}><td>{account.email}</td><td>{cinema?.name ?? (assignment ? 'Rạp không còn khả dụng' : 'Chưa được gán')}</td><td>{assignment ? new Date(assignment.assignedAt).toLocaleDateString('vi-VN') : '—'}</td><td><div className="admin-room-actions"><select aria-label={`Chọn rạp cho ${account.email}`} value={cinemaSelection[account.id] ?? assignment?.cinemaId ?? ''} onChange={event => setCinemaSelection(current => ({ ...current, [account.id]: event.target.value }))}><option value="">Chọn rạp</option>{cinemas.data?.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select><button className="admin-button" disabled={!cinemaSelection[account.id] || (assign.isPending && assign.variables?.userId === account.id)} onClick={() => { const nextCinema = cinemaSelection[account.id]; if (nextCinema) assign.mutate({ userId: account.id, cinemaId: nextCinema }) }}>{assignment ? 'Đổi rạp' : 'Gán rạp'}</button>{assignment && <button className="admin-table-link" disabled={unassign.isPending} onClick={() => { if (window.confirm(`Thu hồi phân công rạp của ${account.email}?`)) unassign.mutate(account.id) }}>Thu hồi</button>}</div></td></tr>
      })}</tbody></table></div>}
      {unassign.isError && <p className="admin-form-error" role="alert">{cinemaErrorMessage(unassign.error)}</p>}
    </section>
  </>
}
