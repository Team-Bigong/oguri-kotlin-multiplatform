import { useEffect, useRef, useState } from "react"
import type { ReactNode } from "react"
import { adminPath, adminTitle, interceptAdminLink, navigation } from "./adminRoute"
import type { AdminPage } from "./adminRoute"
import "./styles/adminShell.css"

type Props = {
  page: AdminPage
  href: (path: string) => string
  onRefresh: () => void
  onLogout: () => void
  children: ReactNode
}

export function AdminShell({ page, href, onRefresh, onLogout, children }: Props) {
  const [expanded, setExpanded] = useState(false)
  const heading = useRef<HTMLHeadingElement>(null)
  const lastPage = useRef(page)
  useEffect(() => {
    if (lastPage.current !== page) {
      setExpanded(false)
      heading.current?.focus()
      lastPage.current = page
    }
    document.title = `${adminTitle(page)} | 오구리 어드민`
  }, [page])
  return (
    <div className="admin-shell">
      <aside className="admin-sidebar">
        <div className="admin-brand">
          <a href={href("/admin")} onClick={interceptAdminLink}>오구리 어드민</a>
          <button className="admin-menu-toggle" aria-controls="admin-navigation" aria-expanded={expanded}
            onClick={() => setExpanded(value => !value)}>메뉴</button>
        </div>
        <nav id="admin-navigation" aria-label="어드민 메뉴" className={expanded ? "is-expanded" : undefined}>
          {navigation.map(group => <section key={group.label}>
            <p>{group.label}</p>
            {group.pages.map(([key, label]) => <a key={key} href={href(adminPath(key))}
              aria-current={page === key ? "page" : undefined} onClick={event => {
                interceptAdminLink(event)
                if (event.defaultPrevented) setExpanded(false)
              }}>{label}</a>)}
          </section>)}
        </nav>
      </aside>
      <main id="admin-main" className={`admin-main admin-page-${page}`}>
        <header className="admin-header">
          <h1 tabIndex={-1} ref={heading}>{adminTitle(page)}</h1>
          <div className="admin-actions">
            <button type="button" onClick={onRefresh}>새로고침</button>
            <button type="button" onClick={onLogout}>로그아웃</button>
          </div>
        </header>
        {children}
      </main>
    </div>
  )
}
