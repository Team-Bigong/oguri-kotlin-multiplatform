import { useEffect, useState } from "react"
import { adminApiClient } from "../../../lib/apiClient"
import { interceptAdminLink } from "../adminRoute"
import type { AdminPage } from "../adminRoute"
import { ActivityControls, CommonFilters, DetailFilters } from "./AnalyticsFilters"
import { Metrics, SectionPanel } from "./AnalyticsFigures"
import { AcquisitionControls } from "./AcquisitionControls"
import { ExplorationPage, ReportPage } from "./ExplorationPage"
import { dateBefore, displayedDates, endpoint, instantText, requestQuery, typeLabels } from "./analyticsModel"
import type { Dashboard, Exploration, SavedDefinition } from "./analyticsModel"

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
          column={section.key === "activity" ? query.get("subject") === "installations" ? 2 : 1 : undefined}
          toolbar={section.key === "activity" ? <ActivityControls query={query} href={href} /> : undefined} />)}
        {page === "overview" && (pinError || pinned.length > 0) && <section className="admin-panel" data-section="pinned">
          <h2>현황에 고정한 리포트</h2>
          {pinError ? <p role="alert">고정한 리포트를 불러오지 못했습니다. <button type="button" onClick={() => setRetry(value => value + 1)}>다시 시도</button></p> :
            <ul className="admin-section-list">{pinned.map(report =>
              <li key={report.id}><a href={href("/admin/analytics/reports/" + report.id)} onClick={interceptAdminLink}>{report.title}</a>
                <span className="admin-small"> · {typeLabels[report.definition.type]}
                  {report.recentDays ? ` · 최근 ${report.recentDays}일` : ` · ${report.definition.filters.from} ~ ${report.definition.filters.to}`}</span>
              </li>)}</ul>}
        </section>}
      </div>
      {page !== "collection" && <p className="admin-status"><a href={href("/admin/analytics/collection")} onClick={interceptAdminLink}>수집 상태 확인</a></p>}
    </>}
  </>
}
