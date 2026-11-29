import { useState } from "react"
import { interceptAdminLink, navigateAdmin } from "../adminRoute"
import { dateBefore, displayedDates, environmentLabels, propertyLabels } from "./analyticsModel"
import type { EventDefinition } from "./analyticsModel"
import type { AdminPage } from "../adminRoute"

type Props = { page: AdminPage, query: URLSearchParams, href: (path: string) => string, definitions?: EventDefinition[] }

const setQuery = (href: Props["href"], values: Record<string, string>) => navigateAdmin(href("?" + new URLSearchParams(values)))

export function CommonFilters({ page, query, href }: Props) {
  const dates = displayedDates(query)
  const [custom, setCustom] = useState(query.get("range") === "custom")
  const range = custom ? "custom" : query.get("range") ?? (query.has("from") ? "custom" : "30")
  const supportsPlatform = page !== "travel" && page !== "collection"
  return <div className="admin-filters" role="group" aria-label="조회 필터">
    <label>기간<select aria-label="기간" value={range} onChange={event => {
      setCustom(event.target.value === "custom")
      if (event.target.value !== "custom") setQuery(href, { range: event.target.value, from: dateBefore(Number(event.target.value)), to: dateBefore(1) })
    }}>
      <option value="7">최근 7일</option><option value="30">최근 30일</option><option value="90">최근 90일</option><option value="custom">직접 선택</option>
    </select></label>
    {range === "custom" && <form key={dates.from + dates.to} className="admin-actions" onSubmit={event => {
      event.preventDefault()
      const values = new FormData(event.currentTarget)
      setQuery(href, { from: String(values.get("from")), to: String(values.get("to")), range: "custom" })
    }}>
      <label>시작일<input name="from" type="date" defaultValue={dates.from} max={dateBefore(0)} required /></label>
      <label>종료일<input name="to" type="date" defaultValue={dates.to} max={dateBefore(0)} required /></label>
      <button type="submit">적용</button>
    </form>}
    {supportsPlatform && <label>플랫폼<select aria-label="플랫폼" value={query.get("platform") ?? ""} onChange={event => setQuery(href, { platform: event.target.value })}>
      <option value="">전체</option><option value="Android">Android</option><option value="iOS">iOS</option>
    </select></label>}
    {page !== "collection" && <label>
      <input type="checkbox" checked={query.get("comparison") === "true"}
        onChange={event => setQuery(href, { comparison: event.target.checked ? "true" : "" })} />
      이전 기간 비교
    </label>}
    {!supportsPlatform && query.has("platform") && <button type="button" onClick={() => setQuery(href, { platform: "" })}>전체 플랫폼으로 전환</button>}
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
        ["CITY", "도시 추천"], ["PERIOD", "기간 추천"], ...(page === "travel" ? [["UNKNOWN", "추천 상세 출처 미상"] as [string, string]] : [])])}
      {(query.has("destination") || query.has("period")) && <button type="button" onClick={() => setQuery(href, { destination: "", period: "" })}>여행지·기간 필터 해제</button>}
    </div>
  }
  if (!["events", "users"].includes(page)) return null
  const property = query.get("property") ?? ""
  return <>
    {page === "events" && <div className="admin-filters">
      <label>이벤트<input list="analytics-event-catalog" key={selectedEvent} defaultValue={eventDefinition?.label ?? selectedEvent}
        onChange={event => {
          const selected = definitions.find(item => [item.name, item.label].includes(event.target.value))
          if (selected) setQuery(href, { event: selected.name, property: "", value: "" })
        }} />
      <datalist id="analytics-event-catalog">{definitions.map(item => <option key={item.name} value={item.label} label={item.name} />)}</datalist></label>
      {select("property", "이벤트 속성", [["", "전체"], ...(eventDefinition?.properties ?? []).map((key): [string, string] => [key, propertyLabels[key] ?? key])])}
      <a href={href("/admin/analytics/explore?" + new URLSearchParams({ event: selectedEvent, ...(property ? { property, value: query.get("value") ?? "" } : {}),
        ...Object.fromEntries([...query].filter(([key]) => key in environmentLabels)) }))} onClick={interceptAdminLink}>탐색에서 열기</a>
    </div>}
    <form className="admin-filters" key={query.toString()} onSubmit={event => {
      event.preventDefault()
      setQuery(href, Object.fromEntries([...new FormData(event.currentTarget)].map(([key, value]) => [key, String(value)])))
    }}>
      {Object.entries(environmentLabels).filter(([key]) => !["campaign", "platform"].includes(key)).map(([name, label]) => textField(name, label))}
      {page === "events" && property && textField("value", "속성 값")}
      <button type="submit">필터 적용</button>
      {select("dimension", "분류", [["", page === "users" ? "기기 모델" : "선택한 이벤트 속성"],
        ...Object.entries(environmentLabels).filter(([key]) => page === "users" ? ["osVersion", "deviceManufacturer", "deviceModel"].includes(key) : key !== "campaign")])}
    </form>
  </>
}

export function ActivityControls({ query, href }: Pick<Props, "query" | "href">) {
  return <>
    <label><span className="admin-small">활성 구분 </span><select value={query.get("subject") ?? "members"}
      onChange={event => setQuery(href, { subject: event.target.value })}>
      <option value="members">회원 계정</option><option value="installations">비회원 설치</option>
    </select></label>
    <label><span className="admin-small">집계 범위 </span><select value={query.get("activityWindow") ?? "1"}
      onChange={event => setQuery(href, { activityWindow: event.target.value })}>
      <option value="1">일간</option><option value="7">7일</option><option value="30">30일</option>
    </select></label>
  </>
}
