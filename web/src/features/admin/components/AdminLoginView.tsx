import type { JSX } from "react"
import "../styles/adminShell.css"

type AdminLoginViewProps = {
  loginUsername: string
  loginPassword: string
  loginLoading: boolean
  errorMessage: string
  onChangeUsername: (value: string) => void
  onChangePassword: (value: string) => void
  onSubmit: () => void
}

export function AdminLoginView({
  loginUsername, loginPassword, loginLoading, errorMessage, onChangeUsername, onChangePassword, onSubmit,
}: AdminLoginViewProps): JSX.Element {
  return <main className="admin-shell admin-auth">
    <form className="admin-panel admin-stack" aria-labelledby="admin-login-heading" onSubmit={event => {
      event.preventDefault()
      if (!loginLoading) onSubmit()
    }}>
      <header className="admin-auth-brand">
        <img src="/assets/official/app-icon.png" alt="" width="52" height="52" />
        <h1 id="admin-login-heading">오구리 어드민</h1>
      </header>
      <label>아이디<input name="username" autoComplete="username" value={loginUsername}
        onChange={event => onChangeUsername(event.target.value)} required /></label>
      <label>비밀번호<input name="password" type="password" autoComplete="current-password" value={loginPassword}
        onChange={event => onChangePassword(event.target.value)} required /></label>
      {errorMessage && <p role="alert" className="admin-warning">{errorMessage}</p>}
      <button className="admin-primary" type="submit" disabled={loginLoading}>{loginLoading ? "로그인 중" : "로그인"}</button>
    </form>
  </main>
}
