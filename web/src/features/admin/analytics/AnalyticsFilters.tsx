import { useState } from "react"
import { interceptAdminLink, navigateAdmin } from "../adminRoute"
import { dateBefore, defaultRecentRange, displayedDates, environmentLabels, propertyLabels, recentRanges } from "./analyticsModel"
import type { EventDefinition } from "./analyticsModel"
import type { AdminPage } from "../adminRoute"
import { AdminIcon } from "../components/AdminIcon"

type Props = { page: AdminPage, query: URLSearchParams, href: (path: string) => string, definitions?: EventDefinition[] }

const setQuery = (href: Props["href"], values: Record<string, string>) => navigateAdmin(href("?" + new URLSearchParams(values)))

export function CommonFilters({ page, query, href }: Props) {
  const dates = displayedDates(query)
  const queryKey = query.toString()
  const [customDraft, setCustomDraft] = useState<string>()
  const [dateError, setDateError] = useState("")
  const range = query.get("range") ?? (query.has("from") || query.has("to") ? "custom" : String(defaultRecentRange))
  const custom = customDraft === queryKey || (range === "custom" && customDraft !== "closed:" + queryKey)
  const supportsPlatform = page !== "travel" && page !== "collection"
  return <div className="admin-query" role="group" aria-label="조회 필터">
    <div className="admin-filters admin-common-filters">
      <div className="admin-range" role="group" aria-label="기간">
        <AdminIcon name="holidays" />
        <div className="admin-segments">
          {recentRanges.map(days => <button type="button" key={days} aria-label={`최근 ${days}일`}
            aria-pressed={!custom && range === String(days)} onClick={() => {
              setCustomDraft(undefined)
              setDateError("")
              setQuery(href, { range: String(days), from: "", to: "" })
            }}>{days}일</button>)}
          <button type="button" aria-expanded={custom} aria-controls="admin-custom-range" onClick={() => {
            setDateError("")
            setCustomDraft(custom ? "closed:" + queryKey : queryKey)
          }}>날짜 직접 선택</button>
        </div>
      </div>
      {supportsPlatform && <label className="admin-platform">플랫폼
        <select aria-label="플랫폼" value={query.get("platform") ?? ""} onChange={event => setQuery(href, { platform: event.target.value })}>
          <option value="">전체</option><option value="Android">Android</option><option value="iOS">iOS</option>
        </select>
      </label>}
      {page !== "collection" && <label className="admin-compare">
        <input type="checkbox" checked={query.get("comparison") === "true"}
          onChange={event => setQuery(href, { comparison: event.target.checked ? "true" : "" })} />
        직전 기간과 비교
      </label>}
      {!supportsPlatform && query.has("platform") && <button type="button" onClick={() => setQuery(href, { platform: "" })}>모든 플랫폼 보기</button>}
    </div>
    {custom && <form id="admin-custom-range" key={dates.from + dates.to} className="admin-filters admin-custom-range" onSubmit={event => {
      event.preventDefault()
      const values = new FormData(event.currentTarget)
      const from = String(values.get("from"))
      const to = String(values.get("to"))
      const duration = (Date.parse(to) - Date.parse(from)) / 86_400_000 + 1
      if (duration < 1 || duration > 90) {
        setDateError(duration < 1 ? "종료일은 시작일과 같거나 늦어야 해요." : "한 번에 최대 90일까지 볼 수 있어요. 기간을 줄여 주세요.")
        return
      }
      setDateError("")
      setQuery(href, { from, to, range: "custom" })
    }}>
      <label>시작일<input name="from" type="date" defaultValue={dates.from} max={dateBefore(0)} required /></label>
      <label>종료일<input name="to" type="date" defaultValue={dates.to} max={dateBefore(0)} required /></label>
      <button type="submit" className="admin-primary">기간 적용</button>
      {dateError && <p role="alert" className="admin-warning">{dateError}</p>}
    </form>}
  </div>
}

export function DetailFilters({ page, query, href, definitions = [] }: Props) {
  const selectedEvent = query.get("event") ?? "app_foregrounded"
  const eventDefinition = definitions.find(item => item.name === selectedEvent)
  const textField = (name: string, label: string) =>
    <label key={name}>{label}<input name={name} defaultValue={query.get(name) ?? ""} maxLength={64} /></label>
  const select = (name: string, label: string, options: Array<[string, string]>) =>
    <label>{label}<select value={query.get(name) ?? ""} onChange={event => setQuery(href, { [name]: event.target.value, ...(name === "property" ? { value: "" } : {}) })}>
      {options.map(([value, text]) => <option key={value} value={value}>{text}</option>)}
    </select></label>
  if (page === "travel" || page === "recommendations") {
    return <div className="admin-filters">
      {select("entry", "진입 경로", [["", "전체"], ...(page === "travel" ? [["DIRECT", "직접 생성"] as [string, string]] : []),
        ["CITY", "도시 추천"], ["PERIOD", "기간 추천"], ...(page === "travel" ? [["UNKNOWN", "추천 상세 (출처 미상)"] as [string, string]] : [])])}
      {(query.has("destination") || query.has("period")) && <button type="button" onClick={() => setQuery(href, { destination: "", period: "" })}>여행지·기간 필터 해제</button>}
    </div>
  }
  if (!["events", "users"].includes(page)) return null
  const property = query.get("property") ?? ""
  const fields = Object.entries(environmentLabels).filter(([key]) => !["campaign", "platform"].includes(key))
  const activeFields = fields.filter(([key]) => query.has(key))
  const hasValue = page === "events" && Boolean(property)
  const inputKey = fields.map(([key]) => query.get(key)).concat(query.get("value")).join("|")
  return <>
    {page === "events" && <div className="admin-filters">
      <label>이벤트<input list="analytics-event-catalog" key={eventDefinition?.label ?? selectedEvent} defaultValue={eventDefinition?.label ?? selectedEvent}
        onChange={event => {
          const selected = definitions.find(item => [item.name, item.label].includes(event.target.value))
          if (selected) setQuery(href, { event: selected.name, property: "", value: "" })
        }} />
      <datalist id="analytics-event-catalog">{definitions.map(item => <option key={item.name} value={item.label} label={item.name} />)}</datalist></label>
      {select("property", "이벤트 속성", [["", "전체"], ...(eventDefinition?.properties ?? []).map((key): [string, string] => [key, propertyLabels[key] ?? key])])}
      <a href={href("/admin/analytics/explore?" + new URLSearchParams({ event: selectedEvent, ...(property ? { property, value: query.get("value") ?? "" } : {}),
        ...Object.fromEntries([...query].filter(([key]) => key in environmentLabels)) }))} onClick={interceptAdminLink}>탐색 분석에서 열기</a>
    </div>}
    <div className="admin-detail-tools">
      {select("dimension", "분류 기준", [["", page === "users" ? "기기 모델 (기본값)" : "선택한 이벤트 속성"],
        ...Object.entries(environmentLabels).filter(([key]) => page === "users" ? ["osVersion", "deviceManufacturer", "deviceModel"].includes(key) : key !== "campaign")])}
      <details className="admin-detail-filters" open={activeFields.length > 0 || hasValue || undefined}>
        <summary>{page === "events" ? "기기·속성 필터" : "기기·버전 필터"}{activeFields.length > 0 ? ` (${activeFields.length})` : ""}</summary>
        <form className="admin-filters admin-advanced-form" key={inputKey} onSubmit={event => {
          event.preventDefault()
          setQuery(href, Object.fromEntries([...new FormData(event.currentTarget)].map(([key, value]) => [key, String(value).trim()])))
        }}>
          {fields.map(([name, label]) => textField(name, label))}
          {hasValue && textField("value", "속성값")}
          <div className="admin-actions">
            <button type="submit" className="admin-primary">필터 적용</button>
            {(activeFields.length > 0 || query.has("value")) && <button type="button" onClick={() =>
              setQuery(href, Object.fromEntries([...fields.map(([key]) => key), "value"].map(key => [key, ""])))
            }>필터 해제</button>}
          </div>
        </form>
      </details>
    </div>
  </>
}

export function ActivityControls({ query, href }: Pick<Props, "query" | "href">) {
  const subject = query.get("subject") === "installations" ? "installations" : "members"
  return <div className="admin-activity-controls">
    <div className="admin-segments" role="group" aria-label="활동 집계 대상">
      <button type="button" aria-pressed={subject === "members"} onClick={() => setQuery(href, { subject: "" })}>회원 계정</button>
      <button type="button" aria-pressed={subject === "installations"} onClick={() => setQuery(href, { subject: "installations" })}>비회원 설치</button>
    </div>
    <label className="admin-activity-window"><span className="admin-visually-hidden">날짜별 활동 집계 기간</span>
      <select value={query.get("activityWindow") ?? "1"} onChange={event => setQuery(href, { activityWindow: event.target.value })}>
        <option value="1">일간 활성</option><option value="7">7일 활성</option><option value="30">30일 활성</option>
      </select>
    </label>
  </div>
}
