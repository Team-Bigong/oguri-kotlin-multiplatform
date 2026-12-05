import { analyticsSectionText, analyticsUnitText } from "./analyticsCopy"

export type Cell = string | number | null
export type EventDefinition = { name: string, label: string, origin: string, properties: string[], countsAsActivity: boolean }
export type AnalyticsWindow = { from: string, to: string, generatedAt: string }
export type Coverage = { startDate: string | null, lastReceivedAt: string | null, source: string }
export type Metric = {
  key: string, label: string, value: number | null, unit: string, numerator?: number | null, denominator?: number | null,
  pending?: number | null, status?: string, link?: string | null,
}
export type Row = { cells: Cell[], status?: string, link?: string | null }
export type Section = {
  key: string, title: string, columns: { label: string, unit?: string | null }[], rows: Row[], source: string,
  note?: string | null, chart: boolean, coverage?: Coverage | null, link?: string | null,
}
export type Dashboard = {
  window: AnalyticsWindow, metrics: Metric[], sections: Section[], comparison?: Dashboard | null,
  eventDefinitions?: EventDefinition[] | null, holidays?: Record<string, string>, testEnabled?: boolean,
}
export type Step = { event: string, conditions: Record<string, string> }
export type Segment = { step: Step, minimumCount: number, maximumCount?: number, daysFromStart?: number }
export type Exploration = {
  type: string, steps: Step[], filters: Record<string, string | boolean>, unit: string,
  interval: string, observation: string, retention: string, dimension?: string, segments: Segment[],
}
export type SavedDefinition<T> = {
  id: string, title: string, definition: T, definitionVersion: number, pinned: boolean, updatedAt: string, recentDays?: number | null,
}
export type Campaign = { code: string, name: string, source: string, medium: string, androidStoreUrl?: string | null, iosStoreUrl?: string | null }

export const endpoint = "/api/admin/v1/analytics"
export const statusLabel: Record<string, string> = {
  uncollected: "수집 시작 전", partial: "일부 날짜는 수집 시작 전", pending: "관측 중", empty: "대상 없음", unavailable: "제공된 데이터 없음", insufficient: "판단할 기록 부족", failed: "조회 실패",
}
export const environmentLabels: Record<string, string> = {
  platform: "플랫폼", appVersion: "앱 버전", osVersion: "OS 버전", deviceManufacturer: "제조사", deviceModel: "기기 모델", campaign: "캠페인",
}
export const propertyLabels: Record<string, string> = {
  rank: "추천 순위", ad_index: "광고 위치", ad_platform: "광고 플랫폼", place_id: "여행지 ID",
  experience_id: "체험 ID", leave_days: "연차 일수", period_id: "추천 카드 순번", recommendation_period_key: "추천 기간",
  photo_index: "사진 순번", share_type: "공유 유형", screen: "화면", page: "페이지", store: "스토어",
  entry_type: "앱 진입 유형", duration_millis: "기록된 이용 시간 (ms)", entry_source: "여행 진입 경로", recommendation_source: "추천 상세",
}
export const typeLabels: Record<string, string> = { trend: "추이", funnel: "퍼널", retention: "재방문", path: "행동 경로" }
export const numberText = (value: number) => new Intl.NumberFormat("ko-KR", { maximumFractionDigits: 1 }).format(value)
export const instantText = (value: string) => new Intl.DateTimeFormat("ko-KR", {
  dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Seoul",
}).format(new Date(value))
export const recentRanges = [7, 30, 90] as const
export const defaultRecentRange = 30
const seoulDate = new Intl.DateTimeFormat("en-CA", {
  year: "numeric", month: "2-digit", day: "2-digit", timeZone: "Asia/Seoul",
})

export const dateBefore = (days: number, now = new Date()): string => {
  const parts = seoulDate.formatToParts(now)
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find(item => item.type === type)?.value
  const today = `${part("year")}-${part("month")}-${part("day")}`
  const date = new Date(today + "T00:00:00Z")
  date.setUTCDate(date.getUTCDate() - days)
  return date.toISOString().slice(0, 10)
}
export const recentRange = (query: URLSearchParams) =>
  recentRanges.find(days => String(days) === query.get("range"))

export const displayedDates = (query: URLSearchParams, now = new Date()) => {
  const days = recentRange(query)
  if (days !== undefined) return { from: dateBefore(days, now), to: dateBefore(1, now) }
  return {
    from: query.get("from") ?? dateBefore(defaultRecentRange, now),
    to: query.get("to") ?? dateBefore(1, now),
  }
}

export const requestQuery = (query: URLSearchParams, dates: ReturnType<typeof displayedDates>) => {
  const copy = new URLSearchParams(query)
  ;["range", "subject", "type", "anchor"].forEach(key => copy.delete(key))
  if (recentRange(query) !== undefined || (!copy.has("from") && !copy.has("to"))) {
    copy.set("from", dates.from)
    copy.set("to", dates.to)
  }
  return copy.toString()
}
export const showCell = (value: Cell, unit?: string | null, state?: string) => {
  if (value == null) return state ? statusLabel[state] ?? "—" : "—"
  if (typeof value === "number") return numberText(value) + analyticsUnitText(unit)
  if (/^\d{4}-\d{2}-\d{2}T/.test(value) && !Number.isNaN(Date.parse(value))) return instantText(value)
  return value
}

export function downloadAnalyticsCsv(dashboard: Dashboard, definition: Exploration) {
  const value = (cell: unknown) => {
    const original = cell == null ? "" : String(cell)
    const text = typeof cell !== "number" && /^[=+\-@\t\r\n]/.test(original) ? "'" + original : original
    return '"' + text.replace(/"/g, '""') + '"'
  }
  const rows: unknown[][] = [
    ["시간대", "Asia/Seoul"], ["집계 시각", dashboard.window.generatedAt], ["정의 버전", 1],
    ["기간 시작", dashboard.window.from], ["기간 종료", dashboard.window.to], ["분석 조건", JSON.stringify(definition)],
  ]
  const append = (result: Dashboard, label: string) => {
    rows.push([], [label, result.window.from, result.window.to])
    for (const source of result.sections) {
      const section = analyticsSectionText(source)
      rows.push([], [section.title, section.source, section.note ?? ""],
        section.columns.map(column => column.label + (column.unit ? ` (${analyticsUnitText(column.unit)})` : "")).concat("상태"),
        ...section.rows.map(row => [...row.cells, statusLabel[row.status ?? ""] ?? ""]))
    }
  }
  append(dashboard, "선택 기간")
  if (dashboard.comparison) append(dashboard.comparison, "직전 기간")
  const blob = new Blob(["\uFEFF" + rows.map(row => row.map(value).join(",")).join("\r\n")], {type: "text/csv;charset=utf-8;"})
  const file = URL.createObjectURL(blob)
  const link = document.createElement("a")
  link.href = file
  link.download = `oguri-${definition.type}-${dashboard.window.from}.csv`
  link.click()
  window.setTimeout(() => URL.revokeObjectURL(file), 1000)
}
