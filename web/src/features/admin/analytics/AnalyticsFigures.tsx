import { useId, useState } from "react"
import { interceptAdminLink } from "../adminRoute"
import { instantText, numberText, showCell, statusLabel } from "./analyticsModel"
import type { Dashboard, Metric, Row, Section } from "./analyticsModel"

type LinkBuilder = (target: string) => string

export function Metrics({ data, href }: { data: Dashboard, href: LinkBuilder }) {
  return <div className="admin-kpis">{data.metrics.map(metric => {
    const before = data.comparison?.metrics.find(item => item.key === metric.key)
    return <article className="admin-kpi" key={metric.key}>
      <h2>{metric.link ? <a href={href(metric.link)} onClick={interceptAdminLink}>{metric.label}</a> : metric.label}</h2>
      <strong>{showCell(metric.value, metric.unit, metric.status)}</strong>
      {metric.denominator != null && <p className="admin-small">{numberText(metric.numerator ?? 0)} / {numberText(metric.denominator)} · 관측 중 {numberText(metric.pending ?? 0)}</p>}
      {before && <p className="admin-small">{comparisonText(metric, before)}</p>}
    </article>
  })}</div>
}

function comparisonText(current: Metric, previous: Metric): string {
  if (previous.value == null || current.value == null) return `직전 기간 비교 · ${statusLabel[previous.status ?? ""] ?? statusLabel[current.status ?? ""] ?? "관측 부족"}`
  if (previous.value === 0) return `직전 ${showCell(0, current.unit)} → 현재 ${showCell(current.value, current.unit)}`
  const change = current.unit === "%" ? current.value - previous.value : (current.value - previous.value) * 100 / previous.value
  return `직전 기간 대비 ${change > 0 ? "+" : ""}${numberText(change)}${current.unit === "%" ? "%p" : "%"}`
}

export function SectionPanel({ section, previous, href, holidays = {}, column, toolbar, rangeStart }: {
  section: Section, previous?: Section, href: LinkBuilder, holidays?: Record<string, string>,
  column?: number, toolbar?: React.ReactNode, rangeStart?: string,
}) {
  const titleId = useId()
  const [tableVisible, setTableVisible] = useState(!section.chart || section.key.startsWith("explore-funnel"))
  const [sort, setSort] = useState<{ index: number, desc: boolean }>()
  const rows = sort ? [...section.rows].sort((a, b) => compareCells(a, b, sort.index, sort.desc)) : section.rows
  const partial = rangeStart && section.coverage?.startDate && rangeStart < section.coverage.startDate
  const missing = section.coverage != null && section.coverage.startDate == null
  return <section className="admin-panel" data-section={section.key} aria-labelledby={titleId}>
    <header><h2 id={titleId}>{section.title}</h2><div className="admin-actions">
      {toolbar}
      {section.link && <a href={href(section.link)} onClick={interceptAdminLink}>전체 보기</a>}
      {section.chart && <button type="button" aria-pressed={tableVisible} onClick={() => setTableVisible(show => !show)}>표 보기</button>}
    </div></header>
    <p className="admin-small">{section.source}{section.note ? " · " + section.note : ""}</p>
    {section.coverage && <p className={`admin-small ${partial || missing ? "admin-warning" : ""}`}>
      {missing ? "수집 시작 전" : `${partial ? "일부 기간 수집 시작 전 · " : ""}수집 시작일 ${section.coverage.startDate}`}
      {section.coverage.lastReceivedAt && " · 마지막 수신 " + instantText(section.coverage.lastReceivedAt)}
    </p>}
    {section.chart && rows.some(row => row.cells.some((cell, index) => index > 0 && (column == null || index === column) && typeof cell === "number")) &&
      <Chart section={section} previous={previous} holidays={holidays} selectedColumn={column} />}
    {tableVisible && rows.length > 0 && <Table section={section} rows={rows} sort={sort} href={href} holidays={holidays}
      onSort={index => setSort(current => ({ index, desc: current?.index === index ? !current.desc : Boolean(section.columns[index].unit) }))} />}
    {rows.length === 0 && <p className="admin-small">{missing ? "이 기간의 수집 기록이 없습니다." : section.key === "store-downloads" ? "데이터 미제공" : "조건에 해당하는 기록이 없습니다."}</p>}
    {previous && tableVisible && previous.rows.length > 0 && <details>
      <summary>직전 기간 표 보기</summary>
      <Table section={previous} rows={previous.rows} href={href} holidays={{}} />
    </details>}
  </section>
}

function compareCells(a: Row, b: Row, index: number, descending: boolean): number {
  const left = a.cells[index]
  const right = b.cells[index]
  if (left == null || right == null) return left == null ? right == null ? 0 : 1 : -1
  const order = typeof left === "number" && typeof right === "number" ? left - right : String(left).localeCompare(String(right), "ko", { numeric: true })
  return descending ? -order : order
}

function Table({ section, rows, sort, onSort, href, holidays }: {
  section: Section, rows: Row[], sort?: {index: number, desc: boolean}, onSort?: (index: number) => void,
  href: LinkBuilder, holidays: Record<string, string>,
}) {
  return <div className="admin-table-wrap" tabIndex={0} role="region" aria-label={section.title + " 표"}>
    <table className="admin-table"><thead><tr>{section.columns.map((column, index) =>
      <th scope="col" key={column.label} data-numeric={column.unit ? true : undefined}
        aria-sort={sort?.index === index ? sort.desc ? "descending" : "ascending" : undefined}>
        {onSort ? <button type="button" onClick={() => onSort(index)}>{column.label}{column.unit ? ` (${column.unit})` : ""}</button>
          : <>{column.label}{column.unit ? ` (${column.unit})` : ""}</>}
      </th>)}</tr></thead>
      <tbody>{rows.map((row, rowIndex) => <tr key={rowIndex}>
        {section.columns.map((column, index) => {
          const cell = row.cells[index]
          const holiday = index === 0 && typeof cell === "string" ? holidays[cell] : undefined
          const text = showCell(cell, column.unit, row.status)
          const linkIndex = section.key === "destination-ranking" ? 1 : 0
          return <td key={index} data-numeric={column.unit ? true : undefined}>
            {row.link && index === linkIndex ? <a href={href(row.link)} onClick={interceptAdminLink}>{text}</a> : text}
            {holiday && <span className="admin-warning"> · {holiday}</span>}
          </td>
        })}
      </tr>)}</tbody>
    </table>
  </div>
}

const palette = ["#086758", "#3d5d9a", "#934210", "#6b4c85", "#45535c"]
const datePattern = /^\d{4}-\d{2}-\d{2}/
function Chart({ section, previous, holidays, selectedColumn }: {
  section: Section, previous?: Section, holidays: Record<string, string>, selectedColumn?: number,
}) {
  const [tooltip, setTooltip] = useState<string>()
  const isTime = section.rows.some(row => datePattern.test(String(row.cells[0])))
  const isExploration = section.key.startsWith("explore-trend")
  const columns = section.columns.map((column, index) => ({ ...column, index }))
    .filter(column => column.index > 0 && column.unit && (selectedColumn == null || selectedColumn === column.index))
  const makePoints = (source: Section) => {
    const xLabels = [...new Set(source.rows.map(row => String(row.cells[0])))].sort((a, b) => isTime ? a.localeCompare(b) : 0)
    return columns.flatMap(column => {
      const groups = new Map<string, Array<{ x: number, name: string, value: number | null, unit?: string | null }>>()
      source.rows.forEach(row => {
        const name = String(row.cells[0])
        const key = isExploration ? row.cells.slice(1, column.index).join(" · ") : column.label
        const value = row.cells[column.index]
        const item = { x: xLabels.indexOf(name), name, value: typeof value === "number" ? value : null, unit: column.unit }
        groups.set(key, [...(groups.get(key) ?? []), item])
      })
      return [...groups].map(([name, points]) => ({ name, points, xLabels }))
    })
  }
  const current = makePoints(section)
  const comparison = previous ? makePoints(previous) : []
  const series = [...current, ...comparison]
  const all = series.flatMap(group => group.points.flatMap(point => point.value == null ? [] : [point.value]))
  if (all.length === 0) return null
  const maximum = Math.max(1, ...all)
  const labels = current[0]?.xLabels ?? []
  const left = 48, right = 635, top = 16, bottom = 168
  const x = (index: number, size: number) => size < 2 ? (left + right) / 2 : left + index * (right - left) / (size - 1)
  const y = (value: number) => bottom - value * (bottom - top) / maximum
  return <figure className="admin-chart" aria-label={section.title + " 차트"}>
    <div className="admin-chart-legend admin-small">{current.map((group, index) =>
      <span key={group.name} style={{color: palette[index % palette.length]}}>● {group.name}</span>)}
      {comparison.length > 0 && <span>┄ 직전 기간</span>}</div>
    <output className="admin-small" aria-live="polite">{tooltip ?? "차트의 점이나 막대를 선택하면 날짜와 값을 확인할 수 있습니다."}</output>
    <svg viewBox="0 0 660 201" aria-label={section.title}>
      {[0, .5, 1].map(fraction => <g key={fraction}><line x1={left} x2={right} y1={y(fraction * maximum)} y2={y(fraction * maximum)} stroke="#dce5e8" />
        <text x={left - 6} y={y(fraction * maximum) + 4} textAnchor="end" className="chart-label">{numberText(fraction * maximum)}</text></g>)}
      {labels.map((label, index) => (index === 0 || index === labels.length - 1 || index % Math.ceil(labels.length / 5) === 0 || holidays[label]) &&
        <text key={label} className="chart-label" x={x(index, labels.length)} y={bottom + 22} textAnchor="middle"
          style={holidays[label] ? {fill: "#934210"} : undefined}>{showCell(label).length > 10 ? label.slice(11, 16) : isTime ? label.slice(5) : label}</text>)}
      {series.map((group, seriesIndex) => {
        const prior = seriesIndex >= current.length
        const colorIndex = current.findIndex(item => item.name === group.name)
        const color = palette[Math.max(colorIndex, 0) % palette.length]
        let previousIndex = -2
        const path = group.points.map(point => {
          if (point.value === null) {
            previousIndex = -2
            return ""
          }
          const command = point.x === previousIndex + 1 ? "L" : "M"
          previousIndex = point.x
          return `${command}${x(point.x, group.xLabels.length)},${y(point.value)}`
        }).join(" ")
        return <g key={group.name + seriesIndex}>
          {isTime && <path d={path} stroke={color} fill="none" strokeWidth="2" strokeDasharray={prior ? "5 5" : undefined} />}
          {group.points.map((point, index) => {
            if (point.value === null) return null
            const description = [showCell(point.name), holidays[point.name], group.name, showCell(point.value, point.unit), prior && "직전 기간"].filter(Boolean).join(" · ")
            const events = { tabIndex: 0, "aria-label": description, className: "chart-point",
              onMouseEnter: () => setTooltip(description), onFocus: () => setTooltip(description), onClick: () => setTooltip(description) }
            return isTime
              ? <circle key={index} {...events} cx={x(point.x, group.xLabels.length)} cy={y(point.value)} r="3.5" fill={prior ? "#fff" : color} stroke={color} />
              : <rect key={index} {...events} x={x(point.x, group.xLabels.length) - 7} y={y(point.value)} width="14" height={Math.max(1, bottom - y(point.value))} fill={color} opacity={prior ? .38 : 1} />
          })}
        </g>
      })}
    </svg>
  </figure>
}
