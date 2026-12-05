import type { JSX } from "react"
import { adminAuthCopy } from "../adminAuthCopy"
import "../styles/adminShell.css"

type AdminLoginViewProps = {
  loginUsername: string
  loginPassword: string
  rememberMe: boolean
  sessionLoading: boolean
  loginLoading: boolean
  errorMessage: string
  onChangeUsername: (value: string) => void
  onChangePassword: (value: string) => void
  onChangeRememberMe: (value: boolean) => void
  onSubmit: () => void
}

export function AdminLoginView({
  loginUsername, loginPassword, rememberMe, sessionLoading, loginLoading, errorMessage,
  onChangeUsername, onChangePassword, onChangeRememberMe, onSubmit,
}: AdminLoginViewProps): JSX.Element {
  const busy = sessionLoading || loginLoading
  return <main className="admin-shell admin-auth">
    <form className="admin-panel admin-stack" aria-labelledby="admin-login-heading" onSubmit={event => {
      event.preventDefault()
      if (!busy) onSubmit()
    }}>
      <header className="admin-auth-brand">
        <img src="/assets/official/app-icon.png" alt="" width="52" height="52" />
        <h1 id="admin-login-heading">오구리 어드민</h1>
      </header>
      <label>아이디<input name="username" autoComplete="username" value={loginUsername}
        onChange={event => onChangeUsername(event.target.value)} required /></label>
      <label>비밀번호<input name="password" type="password" autoComplete="current-password" value={loginPassword}
        onChange={event => onChangePassword(event.target.value)} required /></label>
      <label className="admin-auth-remember">
        <input name="rememberMe" type="checkbox" checked={rememberMe} disabled={busy}
          aria-describedby="admin-remember-hint" onChange={event => onChangeRememberMe(event.target.checked)} />
        <span>{adminAuthCopy.rememberMe}</span>
      </label>
      <small id="admin-remember-hint">{adminAuthCopy.rememberMeHint}</small>
      {errorMessage && <p role="alert" className="admin-warning">{errorMessage}</p>}
      {sessionLoading && <p role="status">{adminAuthCopy.restoring}</p>}
      <button className="admin-primary" type="submit" disabled={busy}>{loginLoading ? "로그인 중" : "로그인"}</button>
    </form>
  </main>
}
