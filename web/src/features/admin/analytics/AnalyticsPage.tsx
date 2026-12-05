import { useEffect, useId, useState } from "react"
import { adminApiClient, adminErrorText } from "../../../lib/apiClient"
import { interceptAdminLink } from "../adminRoute"
import type { AdminPage } from "../adminRoute"
import { AdminIcon } from "../components/AdminIcon"
import { ActivityControls, CommonFilters, DetailFilters } from "./AnalyticsFilters"
import { Metrics, SectionPanel } from "./AnalyticsFigures"
import { AcquisitionControls } from "./AcquisitionControls"
import { ExplorationPage, ReportPage } from "./ExplorationPage"
import { analyticsColumnLabel } from "./analyticsCopy"
import { dateBefore, displayedDates, endpoint, instantText, requestQuery, typeLabels } from "./analyticsModel"
import type { Dashboard, Exploration, SavedDefinition, Section } from "./analyticsModel"

export type AnalyticsPageProps = {
  page: AdminPage,
  query: URLSearchParams,
  href: (target: string, preserve?: boolean) => string,
  refresh: number,
  reportId?: string,
}

export function AnalyticsPage(props: AnalyticsPageProps) {
  const {page, query, href, refresh, reportId} = props
  if (page === "explore") return <ExplorationPage key={query.get("event") ?? "explore"} query={query} href={href} refresh={refresh} />
  if (page === "reports") return <ReportPage key={reportId ?? "list"} query={query} href={href} refresh={refresh} reportId={reportId} />
  return <DashboardPage key={page} {...props} />
}

function DashboardPage({page, query, href, refresh}: AnalyticsPageProps) {
  const dates = displayedDates(query)
  const parameters = requestQuery(query, dates)
  const [settled, setSettled] = useState<{ key: string, error?: string }>()
  const [loaded, setLoaded] = useState<{ parameters: string, data: Dashboard }>()
  const [retry, setRetry] = useState(0)
  const [eventUnit, setEventUnit] = useState(1)
  const [pinned, setPinned] = useState<SavedDefinition<Exploration>[]>([])
  const [pinError, setPinError] = useState(false)
  const [definitions, setDefinitions] = useState<Dashboard["eventDefinitions"]>()
  const key = `${page}?${parameters}/${refresh}/${retry}`
  useEffect(() => {
    const controller = new AbortController()
    const path = page === "overview" ? "overview" : page
    adminApiClient.get<Dashboard>(endpoint + "/" + path + (parameters ? "?" + parameters : ""), controller.signal)
      .then(data => {
        if (controller.signal.aborted) return
        setLoaded({ parameters, data })
        setSettled({ key })
        if (data.eventDefinitions) setDefinitions(data.eventDefinitions)
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return
        setSettled({ key, error: adminErrorText(error, "집계를 불러오지 못했어요.") })
      })
    return () => controller.abort()
  }, [key, page, parameters])
  useEffect(() => {
    if (page !== "overview") return
    const controller = new AbortController()
    setPinError(false)
    adminApiClient.get<SavedDefinition<Exploration>[]>(endpoint + "/reports", controller.signal)
      .then(items => setPinned(items.filter(item => item.pinned)))
      .catch(() => { if (!controller.signal.aborted) setPinError(true) })
    return () => controller.abort()
  }, [page, refresh, retry])
  const data = loaded?.parameters === parameters ? loaded.data : undefined
  const loading = settled?.key !== key
  const error = !loading ? settled?.error : undefined
  const { from, to } = dates
  return <>
    <CommonFilters page={page} query={query} href={href} />
    <DetailFilters page={page} query={query} href={href} definitions={definitions ?? undefined} />
    {page === "acquisition" && <AcquisitionControls query={query} href={href} reload={() => setRetry(value => value + 1)} />}
    <div className="admin-query-meta">
      <span><AdminIcon name="holidays" size={15} /> <time dateTime={from}>{from}</time><span aria-hidden="true">–</span><time dateTime={to}>{to}</time>
        <small>한국 시간</small></span>
      <span role="status">{loading ? "집계를 불러오는 중" : data ? `집계 시각 ${instantText(data.window.generatedAt)}` : ""}
        {to === dateBefore(0) && " · 오늘 데이터는 집계 중"}</span>
    </div>
    {error && <div className="admin-panel admin-message" role="alert">
      <p>{error}{data && " 마지막으로 불러온 집계예요."}</p>
      <button type="button" onClick={() => setRetry(value => value + 1)}>다시 시도</button>
    </div>}
    {loading && !data && <div className="admin-loading-layout" aria-hidden="true">
      {["overview", "users", "travel"].includes(page) && <div className="admin-kpis">
        {Array.from({ length: page === "travel" ? 3 : 4 }, (_, index) => <div className="admin-skeleton admin-skeleton-kpi" key={index} />)}
      </div>}
      <div className="admin-skeleton admin-skeleton-chart" />
    </div>}
    {data && <>
      {data.metrics.length > 0 && <Metrics data={data} href={href} />}
      <div className="admin-sections">
        {data.sections.map(section => <SectionPanel key={section.key}
          section={section} previous={data.comparison?.sections.find(item => item.key === section.key)}
          href={href} holidays={data.holidays} rangeStart={data.window.from} compact={page === "overview"}
          column={section.key === "activity" ? query.get("subject") === "installations" ? 2 : 1
            : section.key === "event-trend" ? eventUnit : undefined}
          toolbar={section.key === "activity" ? <ActivityControls query={query} href={href} />
            : section.key === "event-trend" ? <label><span className="admin-small">차트에 표시할 지표 </span>
              <select value={eventUnit} onChange={event => setEventUnit(Number(event.target.value))}>
                {section.columns.slice(1).map((item, index) => <option key={item.label} value={index + 1}>{analyticsColumnLabel(item.label)}</option>)}
              </select></label> : undefined} />)}
        {data.testEnabled && <VerificationPanel href={href} />}
        {page === "overview" && (pinError || pinned.length > 0) && <section className="admin-panel" data-section="pinned">
          <h2>현황에 고정한 리포트</h2>
          {pinError ? <p role="alert">고정한 리포트를 불러오지 못했어요. <button type="button" onClick={() => setRetry(value => value + 1)}>다시 시도</button></p> :
            <ul className="admin-section-list">{pinned.map(report =>
              <li key={report.id}><a href={href("/admin/analytics/reports/" + report.id, false)} onClick={interceptAdminLink}>{report.title}</a>
                <span className="admin-small"> · {typeLabels[report.definition.type]}
                  {report.recentDays ? ` · 최근 ${report.recentDays}일` : ` · ${report.definition.filters.from} ~ ${report.definition.filters.to}`}</span>
              </li>)}</ul>}
        </section>}
      </div>
      {page !== "collection" && <p className="admin-status"><a href={href("/admin/analytics/collection")} onClick={interceptAdminLink}>수집 상태 확인</a></p>}
    </>}
  </>
}

function VerificationPanel({ href }: { href: (path: string) => string }) {
  const title = useId()
  const [code, setCode] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [events, setEvents] = useState<Section>()
  return <section className="admin-panel" aria-labelledby={title}>
    <header><h2 id={title}>테스트 이벤트</h2></header>
    <form className="admin-actions" onSubmit={event => {
      event.preventDefault()
      setBusy(true)
      setError("")
      setEvents(undefined)
      adminApiClient.get<Array<{ name: string, status: string, properties: Record<string, string>, receivedAt: string }>>(
        endpoint + "/collection/test-events?" + new URLSearchParams({code}),
      ).then(rows => setEvents({
        key: "test-events", title: "검증 결과", chart: false, source: "검증 환경",
        columns: [{ label: "이벤트" }, { label: "검증 결과" }, { label: "허용 속성" }, { label: "수신 시각" }],
        rows: rows.map(row => ({ cells: [row.name, row.status === "accepted" ? "수락" : "거절",
          Object.entries(row.properties).map(([key, value]) => `${key}=${value}`).join(", "), row.receivedAt] })),
      })).catch(() => setError("테스트 이벤트를 불러오지 못했어요. 실행 코드를 확인해 주세요."))
        .finally(() => setBusy(false))
    }}>
      <label>테스트 실행 코드 <input value={code} onChange={event => setCode(event.target.value)} maxLength={64}
        pattern="[a-z0-9][a-z0-9_\-]{0,63}" required /></label>
      <button type="submit" disabled={busy}>조회</button>
      {busy && <span role="status">불러오는 중</span>}
    </form>
    {error && <p role="alert">{error}</p>}
    {events && <SectionPanel section={events} href={href} />}
  </section>
}
