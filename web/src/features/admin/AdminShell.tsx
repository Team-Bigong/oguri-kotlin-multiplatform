import { useEffect, useRef, useState } from "react"
import type { ReactNode } from "react"
import { adminAuthCopy } from "./adminAuthCopy"
import { adminPath, adminTitle, interceptAdminLink, navigation } from "./adminRoute"
import type { AdminPage } from "./adminRoute"
import { AdminIcon } from "./components/AdminIcon"
import "./styles/adminShell.css"

type Props = {
  page: AdminPage
  href: (path: string, preserve?: boolean) => string
  onRefresh: () => void
  onLogout: () => void
  logoutLoading: boolean
  logoutError: string
  children: ReactNode
}

export function AdminShell({ page, href, onRefresh, onLogout, logoutLoading, logoutError, children }: Props) {
  const [expanded, setExpanded] = useState(false)
  const heading = useRef<HTMLHeadingElement>(null)
  const menu = useRef<HTMLButtonElement>(null)
  const lastPage = useRef(page)
  useEffect(() => {
    if (lastPage.current !== page) {
      setExpanded(false)
      window.scrollTo(0, 0)
      heading.current?.focus({ preventScroll: true })
      lastPage.current = page
    }
    document.title = `${adminTitle(page)} | 오구리 어드민`
  }, [page])
  return (
    <div className="admin-shell" data-menu-expanded={expanded}>
      <a className="admin-skip" href="#admin-main" onClick={event => {
        event.preventDefault()
        heading.current?.focus()
      }}>본문으로 건너뛰기</a>
      <aside className="admin-sidebar" onKeyDown={event => {
        if (event.key !== "Escape" || !expanded) return
        setExpanded(false)
        menu.current?.focus()
      }}>
        <div className="admin-brand">
          <a href={href(adminPath("overview"), false)} aria-label="오구리 어드민" onClick={event => {
            interceptAdminLink(event)
            if (!event.defaultPrevented || page !== "overview") return

            setExpanded(false)
            window.scrollTo(0, 0)
            heading.current?.focus({ preventScroll: true })
            onRefresh()
          }}>
            <img src="/assets/official/app-icon.png" alt="" width="34" height="34" />
            <span className="admin-brand-name">오구리 <small>어드민</small></span>
          </a>
          <button className="admin-menu-toggle" ref={menu} type="button" aria-controls="admin-navigation" aria-expanded={expanded}
            aria-label={expanded ? "메뉴 접기" : "메뉴 펼치기"} onClick={() => setExpanded(value => !value)}>
            <AdminIcon name={expanded ? "close" : "menu"} /><span>메뉴</span>
          </button>
        </div>
        <nav id="admin-navigation" aria-label="어드민 메뉴">
          {navigation.map(group => <section key={group.label} aria-label={group.label}>
            <p aria-hidden="true">{group.label}</p>
            {group.pages.map(([key, label]) => <a key={key} href={href(adminPath(key))} title={label} aria-label={label}
              aria-current={page === key ? "page" : undefined} onClick={event => {
                interceptAdminLink(event)
                if (event.defaultPrevented && page === key && expanded) {
                  setExpanded(false)
                  heading.current?.focus()
                }
              }}><AdminIcon name={key} /><span>{label}</span></a>)}
          </section>)}
        </nav>
      </aside>
      <main id="admin-main" className={`admin-main admin-page-${page}`}>
        <header className="admin-header">
          <h1 tabIndex={-1} ref={heading}>{adminTitle(page)}</h1>
          <div className="admin-actions admin-header-actions">
            <button type="button" onClick={onRefresh}><AdminIcon name="refresh" /><span>새로고침</span></button>
            <button type="button" onClick={onLogout} disabled={logoutLoading}>
              <AdminIcon name="logout" /><span>{logoutLoading ? adminAuthCopy.logoutPending : "로그아웃"}</span>
            </button>
          </div>
        </header>
        {logoutError && <p role="alert" className="admin-warning">{logoutError}</p>}
        {children}
      </main>
    </div>
  )
}
