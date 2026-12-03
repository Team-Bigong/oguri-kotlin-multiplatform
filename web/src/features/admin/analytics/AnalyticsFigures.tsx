import { useId, useMemo, useState } from "react"
import { interceptAdminLink } from "../adminRoute"
import { AdminIcon } from "../components/AdminIcon"
import type { AdminIconName } from "../components/AdminIcon"
import { buildTimeline, categoricalBars, HorizontalBars, isTimeline, numericColumns, recommendationBars, TimelineChart } from "./AnalyticsChart"
import { analyticsSectionText, analyticsUnitText } from "./analyticsCopy"
import { instantText, numberText, showCell, statusLabel } from "./analyticsModel"
import type { Dashboard, Metric, Row, Section } from "./analyticsModel"

type LinkBuilder = (target: string) => string

const metricIcons: Record<string, AdminIconName> = {
  "active-members": "users", "active-installations": "acquisition", registrations: "members",
  "travel-created": "travel", "travel-activation": "flag", "travel-joined": "users", onboarding: "flag",
}

const sectionLinkLabel: Record<string, string> = {
  "destination-ranking": "추천 탐색 보기", "recommendation-travel": "추천 탐색 보기", "event-summary": "이벤트 분석 보기",
}

export function Metrics({ data, href }: { data: Dashboard, href: LinkBuilder }) {
  return <div className="admin-kpis" aria-label="핵심 지표">{data.metrics.map(metric => {
    const before = data.comparison?.metrics.find(item => item.key === metric.key)
    const value = metric.value == null ? "—" : numberText(metric.value)
    const detail = <>
      <header className="admin-kpi-heading">
        <AdminIcon name={metricIcons[metric.key] ?? "events"} size={17} />
        <h2>{metric.label}</h2>
        {metric.link && <AdminIcon name="arrow" size={16} />}
      </header>
      <div className="admin-kpi-value" data-missing={metric.value == null}>
        <strong>{value}</strong>{metric.value != null && <span>{analyticsUnitText(metric.unit)}</span>}
      </div>
      <div className="admin-kpi-caption">
        {metric.value == null && <span>{statusLabel[metric.status ?? ""] ?? "집계값 없음"}</span>}
        {metricSampleText(metric)}
        {before && <span data-direction={before.value != null && metric.value != null
          ? Math.sign(metric.value - before.value) : undefined}>{comparisonText(metric, before)}</span>}
      </div>
    </>
    return <article className="admin-kpi" key={metric.key}>
      {metric.link ? <a href={href(metric.link)} aria-label={metric.label} onClick={interceptAdminLink}>{detail}</a> : <div>{detail}</div>}
    </article>
  })}</div>
}

function metricSampleText(metric: Metric) {
  if (metric.numerator == null || metric.denominator == null) return null
  const unit = metric.key === "travel-activation" ? "건" : metric.key === "onboarding" ? "명" : undefined
  const outcome = metric.key === "travel-activation" ? " 활성화" : metric.key === "onboarding" ? " 완료" : ""
  return <>
    <span>{showCell(metric.denominator, unit)} 중 {showCell(metric.numerator, unit)}{outcome}</span>
    {metric.pending ? <span>{showCell(metric.pending, unit)} 관측 중</span> : null}
  </>
}

function comparisonText(current: Metric, previous: Metric): string {
  if (previous.value == null || current.value == null) return "직전 기간과 비교할 값이 없어요"
  if (previous.value === current.value) return "직전 기간과 같아요"
  if (previous.value === 0 && current.unit !== "%") return `직전 기간 ${showCell(0, current.unit)} → 선택 기간 ${showCell(current.value, current.unit)}`
  const change = current.unit === "%" ? current.value - previous.value : (current.value - previous.value) * 100 / previous.value
  return `직전 기간 대비 ${change > 0 ? "+" : ""}${numberText(change)}${current.unit === "%" ? "%p" : "%"}`
}

export function SectionPanel({ section: currentResult, previous: previousResult, href, holidays = {}, column, toolbar, rangeStart, compact = false }: {
  section: Section, previous?: Section, href: LinkBuilder, holidays?: Record<string, string>,
  column?: number, toolbar?: React.ReactNode, rangeStart?: string, compact?: boolean,
}) {
  const titleId = useId()
  const section = useMemo(() => analyticsSectionText(currentResult), [currentResult])
  const previous = useMemo(() => previousResult && analyticsSectionText(previousResult), [previousResult])
  const [tableOverride, setTableOverride] = useState<boolean>()
  const [sort, setSort] = useState<{ index: number, desc: boolean }>()
  const [plotColumn, setPlotColumn] = useState<number>()
  const rows = useMemo(() => sort ? [...section.rows].sort((a, b) => compareCells(a, b, sort.index, sort.desc)) : section.rows, [section.rows, sort])
  const partial = Boolean(rangeStart && section.coverage?.startDate && rangeStart < section.coverage.startDate)
  const missing = section.coverage != null && section.coverage.startDate == null
  const isRanking = compact && section.key === "destination-ranking" && section.rows.length > 0
  const isRetention = section.key.startsWith("users-retention-") || section.key.startsWith("explore-retention")
  const retentionColumn = isRetention ? section.columns.findIndex(column => column.unit === "%") : -1
  const timeline = isTimeline(section)
  const plotted = useMemo(() => {
    if (!section.chart) return {}
    const candidates = numericColumns(section)
    const mixedUnits = new Set(candidates.map(candidate => candidate.unit)).size > 1
    const indices = column != null ? [column] : mixedUnits || !timeline
      ? [candidates.find(candidate => candidate.index === plotColumn)?.index ?? candidates[0]?.index] : candidates.map(candidate => candidate.index)
    const valid = indices.filter((index): index is number => index != null && candidates.some(candidate => candidate.index === index))
    if (valid.length === 0) return {}
    if (timeline) return {
      current: buildTimeline(section, valid), prior: previous && buildTimeline(previous, valid),
      picker: mixedUnits && column == null ? candidates : undefined, selected: valid[0],
    }
    return { bars: categoricalBars(section, valid[0], previous), unit: section.columns[valid[0]].unit }
  }, [section, previous, column, plotColumn, timeline])
  const flow = recommendationBars(section, previous)
  const bars = plotted.bars ?? flow
  const hasVisual = isRanking || Boolean(plotted.current || bars)
  const tableVisible = !hasVisual || (tableOverride ?? section.key.startsWith("explore-funnel"))
  const empty = rows.length === 0 || (!hasVisual && section.chart && rows.every(row => row.cells.slice(1).every(cell => cell == null)))
  const emptyText = section.key === "store-downloads" ? "선택한 조건에 맞는 스토어 다운로드 집계가 없어요."
    : missing ? "아직 수집한 기록이 없어요." : "선택한 조건에 맞는 기록이 없어요."
  return <section className="admin-panel admin-figure-panel" data-section={section.key} aria-labelledby={titleId}>
    <header>
      <h2 id={titleId}>{section.title}</h2>
      <div className="admin-actions admin-figure-actions">
        {section.link && <a className="admin-inline-link" href={href(section.link)} onClick={interceptAdminLink}>
          {sectionLinkLabel[section.key] ?? "상세 보기"}<AdminIcon name="arrow" size={15} />
        </a>}
        {hasVisual && <button className="admin-table-toggle" type="button" aria-pressed={tableVisible}
          onClick={() => setTableOverride(!tableVisible)}><AdminIcon name="table" size={16} />표 보기</button>}
      </div>
    </header>
    {(toolbar || plotted.picker) && <div className="admin-figure-tools">
      {toolbar}
      {plotted.picker && <label>차트에 표시할 지표
        <select value={plotted.selected} onChange={event => setPlotColumn(Number(event.target.value))}>
          {plotted.picker.map(candidate => <option value={candidate.index} key={candidate.index}>{candidate.label}</option>)}
        </select>
      </label>}
    </div>}
    {isRanking && <Ranking section={section} href={href} />}
    {bars && <HorizontalBars title={section.title} bars={bars} unit={plotted.unit ?? section.columns[1]?.unit} />}
    {plotted.current && <TimelineChart current={plotted.current} prior={plotted.prior}
      title={section.title} holidays={holidays} />}
    {empty && <div className="admin-empty">
      <AdminIcon name={missing ? "collection" : "events"} size={24} />
      <p>{emptyText}</p>
      {missing && <a href={href("/admin/analytics/collection")} onClick={interceptAdminLink}>수집 상태 확인</a>}
    </div>}
    {retentionColumn >= 0 && rows.some(row => typeof row.cells[retentionColumn] === "number") && <div className="admin-retention-legend" aria-label="재방문율 색상 범위">
      <span>0%</span><div aria-hidden="true" /><span>100%</span>
    </div>}
    {tableVisible && rows.length > 0 && <Table section={section} rows={rows} sort={sort} href={href} holidays={holidays} heatColumn={retentionColumn}
      onSort={index => setSort(current => ({ index, desc: current?.index === index ? !current.desc : Boolean(section.columns[index].unit) }))} />}
    {previous && previous.rows.length > 0 && (tableVisible || !plotted.current) && <details className="admin-comparison-table">
      <summary>직전 기간 표 보기</summary>
      <Table section={previous} rows={previous.rows} href={href} holidays={{}} heatColumn={retentionColumn} />
    </details>}
    <footer className="admin-figure-meta">
      <span>{section.source}</span>
      {section.note && <span>{section.note}</span>}
      {section.coverage?.startDate && <span className={partial ? "admin-warning" : undefined}>
        {partial ? "일부 날짜는 수집 시작 전 · " : ""}수집 시작 {section.coverage.startDate}
        {section.coverage.lastReceivedAt && " · 마지막 수신 " + instantText(section.coverage.lastReceivedAt)}
      </span>}
    </footer>
  </section>
}

function Ranking({ section, href }: { section: Section, href: LinkBuilder }) {
  const maximum = Math.max(1, ...section.rows.map(row => typeof row.cells[2] === "number" ? row.cells[2] : 0))
  return <div className="admin-ranking">
    <div className="admin-rank-head" aria-hidden="true"><span>여행지</span><span>상세 조회</span></div>
    <ol>
      {section.rows.map((row, index) => {
        const value = row.cells[2]
        const cells = <>
          <span className="admin-rank-number">{row.cells[0]}</span>
          <span className="admin-rank-label">{row.cells[1]}</span>
          <span className="admin-rank-values"><strong><span className="admin-visually-hidden">상세 조회 </span>
            {showCell(value, section.columns[2]?.unit, row.status)}</strong>
            <small>저장 {showCell(row.cells[3], section.columns[3]?.unit, row.status)}</small></span>
          <span className="admin-rank-bar" aria-hidden="true">
            <span style={{ width: `${typeof value === "number" ? value * 100 / maximum : 0}%` }} />
          </span>
        </>
        return <li key={row.link ?? index}>{row.link
          ? <a href={href(row.link)} onClick={interceptAdminLink}>{cells}</a>
          : <div>{cells}</div>}</li>
      })}
    </ol>
  </div>
}

function compareCells(a: Row, b: Row, index: number, descending: boolean): number {
  const left = a.cells[index]
  const right = b.cells[index]
  if (left == null || right == null) return left == null ? right == null ? 0 : 1 : -1
  const order = typeof left === "number" && typeof right === "number" ? left - right : String(left).localeCompare(String(right), "ko", { numeric: true })
  return descending ? -order : order
}

function Table({ section, rows, sort, onSort, href, holidays, heatColumn }: {
  section: Section, rows: Row[], sort?: {index: number, desc: boolean}, onSort?: (index: number) => void,
  href: LinkBuilder, holidays: Record<string, string>, heatColumn: number,
}) {
  return <div className="admin-table-wrap" tabIndex={0} role="region" aria-label={section.title + " 표"}>
    <table className="admin-table"><thead><tr>{section.columns.map((column, index) =>
      <th scope="col" key={index} data-numeric={column.unit ? true : undefined}
        aria-sort={sort?.index === index ? sort.desc ? "descending" : "ascending" : undefined}>
        {onSort ? <button type="button" onClick={() => onSort(index)}>{column.label}{column.unit ? ` (${analyticsUnitText(column.unit)})` : ""}
          <span className="admin-sort-arrow" aria-hidden="true">{sort?.index === index ? sort.desc ? "↓" : "↑" : "↕"}</span>
        </button> : <>{column.label}{column.unit ? ` (${analyticsUnitText(column.unit)})` : ""}</>}
      </th>)}</tr></thead>
      <tbody>{rows.map((row, rowIndex) => <tr key={rowIndex}>
        {section.columns.map((column, index) => {
          const cell = row.cells[index]
          const holiday = index === 0 && typeof cell === "string" ? holidays[cell] : undefined
          const heat = index === heatColumn && typeof cell === "number" ? Math.min(100, Math.max(0, cell)) / 200 : null
          const text = showCell(cell, column.unit, row.status)
          const linkIndex = section.key === "destination-ranking" ? 1 : 0
          return <td key={index} data-numeric={column.unit ? true : undefined} data-missing={cell == null ? true : undefined}>
            {row.link && index === linkIndex ? <a href={href(row.link)} onClick={interceptAdminLink}>{text}</a>
              : heat != null ? <span className="admin-retention-cell" style={{ backgroundColor: `rgba(79,195,175,${heat})` }}>{text}</span>
                : text}
            {holiday && <span className="admin-warning"> · {holiday}</span>}
          </td>
        })}
      </tr>)}</tbody>
    </table>
  </div>
}
