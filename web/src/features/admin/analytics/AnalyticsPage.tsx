import { useEffect, useId, useState } from "react"
import { adminApiClient } from "../../../lib/apiClient"
import { interceptAdminLink } from "../adminRoute"
import type { AdminPage } from "../adminRoute"
import { ActivityControls, CommonFilters, DetailFilters } from "./AnalyticsFilters"
import { Metrics, SectionPanel } from "./AnalyticsFigures"
import { AcquisitionControls } from "./AcquisitionControls"
import { ExplorationPage, ReportPage } from "./ExplorationPage"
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
  const parameters = requestQuery(query)
  const [state, setState] = useState<{ key: string, data?: Dashboard, error?: string }>()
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
        setState({ key, data })
        if (data.eventDefinitions) setDefinitions(data.eventDefinitions)
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return
        setState({ key, error: error instanceof Error ? error.message : "집계를 불러오지 못했습니다." })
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
  const data = state?.key === key ? state.data : undefined
  return <>
    <CommonFilters page={page} query={query} href={href} />
    <DetailFilters page={page} query={query} href={href} definitions={definitions ?? undefined} />
    {page === "acquisition" && <AcquisitionControls query={query} href={href} reload={() => setRetry(value => value + 1)} />}
    <p className="admin-status">한국 시간 · {displayedDates(query).from} ~ {displayedDates(query).to}
      {data && " · 집계 반영 기준 " + instantText(data.window.generatedAt)}
      {displayedDates(query).to === dateBefore(0) && " · 오늘 집계 중"}
    </p>
    {state?.key === key && state.error && <div className="admin-panel" role="alert">
      <p>{state.error}</p><button type="button" onClick={() => setRetry(value => value + 1)}>다시 시도</button>
    </div>}
    {state?.key !== key && <div className="admin-panel" role="status">
      <p>불러오는 중</p><div className="admin-skeleton" aria-hidden="true" />
    </div>}
    {data && <>
      {data.metrics.length > 0 && <Metrics data={data} href={href} />}
      <div className="admin-sections">
        {data.sections.map(section => <SectionPanel key={section.key}
          section={section} previous={data.comparison?.sections.find(item => item.key === section.key)}
          href={href} holidays={data.holidays} rangeStart={data.window.from}
          column={section.key === "activity" ? query.get("subject") === "installations" ? 2 : 1
            : section.key === "event-trend" ? eventUnit : undefined}
          toolbar={section.key === "activity" ? <ActivityControls query={query} href={href} />
            : section.key === "event-trend" ? <label><span className="admin-small">집계 단위 </span>
              <select value={eventUnit} onChange={event => setEventUnit(Number(event.target.value))}>
                {section.columns.slice(1).map((item, index) => <option key={item.label} value={index + 1}>{item.label}</option>)}
              </select></label> : undefined} />)}
        {data.testEnabled && <VerificationPanel href={href} />}
        {page === "overview" && (pinError || pinned.length > 0) && <section className="admin-panel" data-section="pinned">
          <h2>현황에 고정한 리포트</h2>
          {pinError ? <p role="alert">고정한 리포트를 불러오지 못했습니다. <button type="button" onClick={() => setRetry(value => value + 1)}>다시 시도</button></p> :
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
      })).catch(() => setError("테스트 이벤트를 불러오지 못했습니다. 실행 코드를 확인해 주세요."))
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
