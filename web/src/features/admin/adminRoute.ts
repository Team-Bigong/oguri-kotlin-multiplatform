import { useEffect, useState } from "react"
import { recentRange } from "./analytics/analyticsModel"

export const navigation = [
  { label: "분석", pages: [
    ["overview", "현황"], ["users", "사용자"], ["acquisition", "유입"], ["recommendations", "추천 탐색"],
    ["travel", "여행 계획"], ["events", "이벤트 분석"], ["explore", "탐색 분석"], ["reports", "저장한 리포트"],
  ] },
  { label: "운영", pages: [["collection", "수집 상태"]] },
  { label: "데이터 관리", pages: [
    ["destinations", "장소"], ["countries", "국가"], ["members", "사용자 관리"], ["holidays", "공휴일"],
  ] },
] as const

export type AdminPage = typeof navigation[number]["pages"][number][0]
const adminPages = navigation.flatMap(group => Array.from<readonly [AdminPage, string]>(group.pages))
const management = new Set<AdminPage>(navigation[2].pages.map(([page]) => page))

export const managePage = (page: AdminPage): boolean => management.has(page)
export const adminTitle = (page: AdminPage): string => adminPages.find(([key]) => key === page)?.[1] ?? "현황"
export const adminPath = (page: AdminPage): string => page === "overview" ? "/admin"
  : `/admin/${managePage(page) ? "manage" : "analytics"}/${page}`

const commonSettings = ["from", "to", "platform", "comparison", "range"]

const readRoute = () => {
  const hash = window.location.hash
  const hashMode = /^#\/admin(?:[/?]|$)/.test(hash)
  const [path, query] = (hashMode ? hash.slice(1) : window.location.pathname + window.location.search).split("?")
  const normalized = path.replace(/\/$/, "")
  const reportId = /^\/admin\/analytics\/reports\/([a-f0-9-]{36})$/i.exec(normalized)?.[1]
  const page = reportId ? "reports" : adminPages.find(([value]) => adminPath(value) === normalized)?.[0] ?? "overview"
  const filters = new URLSearchParams(query)
  let canonicalHref: string | undefined
  if (recentRange(filters) !== undefined && (filters.has("from") || filters.has("to"))) {
    filters.delete("from")
    filters.delete("to")
    const { pathname, search } = window.location
    canonicalHref = hashMode ? `${pathname}${search}#${path}?${filters}` : `${path}?${filters}${hash}`
  }
  return { page, reportId, hashMode, query: filters, canonicalHref }
}

export const useAdminRoute = () => {
  const [state, setState] = useState(readRoute)
  useEffect(() => {
    const update = () => {
      const route = readRoute()
      if (route.canonicalHref) window.history.replaceState(window.history.state, "", route.canonicalHref)
      setState(route)
    }
    update()
    window.addEventListener("popstate", update)
    window.addEventListener("hashchange", update)
    return () => {
      window.removeEventListener("popstate", update)
      window.removeEventListener("hashchange", update)
    }
  }, [])
  const href = (destination: string, preserve = true): string => {
    const [path, query] = destination.split("?")
    const basePath = path || (state.reportId ? adminPath("reports") + "/" + state.reportId : adminPath(state.page))
    const filters = new URLSearchParams(preserve && path === "" ? state.query : undefined)
    if (preserve) commonSettings.forEach(key => {
      const value = state.query.get(key)
      if (value != null) filters.set(key, value)
    })
    new URLSearchParams(query).forEach((value, key) => {
      if (value === "") filters.delete(key)
      else filters.set(key, value)
    })
    const parameters = filters.toString()
    return `${state.hashMode ? "/#" : ""}${basePath}${parameters ? `?${parameters}` : ""}`
  }
  return { page: state.page, reportId: state.reportId, query: state.query, href }
}

export const navigateAdmin = (href: string) => {
  const current = window.location.pathname + window.location.search + window.location.hash
  if (current === href) return
  window.history.pushState(null, "", href)
  window.dispatchEvent(new PopStateEvent("popstate"))
}

export const interceptAdminLink = (event: React.MouseEvent<HTMLAnchorElement>) => {
  if (event.button !== 0 || event.metaKey || event.ctrlKey || event.altKey || event.shiftKey) return
  event.preventDefault()
  navigateAdmin(event.currentTarget.getAttribute("href") ?? "/admin")
}
