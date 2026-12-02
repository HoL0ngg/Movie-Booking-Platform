import { useState, type FormEvent } from 'react'
import { showToast } from '../../shared/toast'
import { PasswordInput } from './PasswordInput'
import { useAuth } from './hooks'

export function ChangePasswordPage() {
  const { changePassword } = useAuth()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (!current) return showToast('Vui lòng nhập mật khẩu hiện tại', 'error')
    if (next.length < 8) return showToast('Mật khẩu mới tối thiểu 8 ký tự', 'error')
    if (next.length > 72) return showToast('Mật khẩu mới tối đa 72 ký tự', 'error')
    if (next === current) return showToast('Mật khẩu mới phải khác mật khẩu hiện tại', 'error')
    if (next !== confirm) return showToast('Mật khẩu xác nhận không khớp', 'error')
    changePassword.mutate(
      { currentPassword: current, newPassword: next },
      { onSuccess: () => { setCurrent(''); setNext(''); setConfirm('') } },
    )
  }

  return (
    <div className="page-width page-top account-page">
      <div className="page-title">
        <p className="eyebrow">Tài khoản</p>
        <h1>Đổi mật khẩu</h1>
      </div>

      <form className="account-card" onSubmit={submit} noValidate>
        <label>Mật khẩu hiện tại
          <PasswordInput autoComplete="current-password" value={current}
            onChange={e => setCurrent(e.target.value)} />
        </label>
        <label>Mật khẩu mới
          <PasswordInput autoComplete="new-password" value={next}
            onChange={e => setNext(e.target.value)} />
        </label>
        <label>Xác nhận mật khẩu mới
          <PasswordInput autoComplete="new-password" value={confirm}
            onChange={e => setConfirm(e.target.value)} />
        </label>
        <button className="primary-button wide" disabled={changePassword.isPending}>
          {changePassword.isPending ? 'Đang lưu…' : 'Đổi mật khẩu'}
        </button>
      </form>
    </div>
  )
}