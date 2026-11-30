import { useLayoutEffect, useMemo, useRef, useState } from "react"
import type { PointerEvent } from "react"
import { AdminIcon } from "../components/AdminIcon"
import { analyticsUnitText } from "./analyticsCopy"
import { numberText, showCell, statusLabel } from "./analyticsModel"
import type { Row, Section } from "./analyticsModel"

const seriesColors = ["#086758", "#3d5d9a", "#934210", "#6b4c85", "#45535c"]
const datePattern = /^\d{4}-\d{2}-\d{2}(?:T.+)?$/
const minuteFormat = new Intl.DateTimeFormat("ko-KR", { hour: "2-digit", minute: "2-digit", hourCycle: "h23", timeZone: "Asia/Seoul" })
const maxPlottedSeries = 5

type Series = { key: string, label: string, unit?: string | null, values: Array<number | null> }
type Timeline = { dates: string[], series: Series[] }

const asNumber = (value: unknown) => typeof value === "number" && Number.isFinite(value) ? value : null

export function isTimeline(section: Section) {
  return section.rows.length > 0 && section.rows.every(row => datePattern.test(String(row.cells[0])))
}

export function numericColumns(section: Section) {
  return section.columns.flatMap(({ label, unit }, index) =>
    index > 0 && unit && section.rows.some(row => asNumber(row.cells[index]) !== null) ? [{ label, unit, index }] : []
  )
}

export function buildTimeline(section: Section, indices: number[]): Timeline | undefined {
  const dates = [...new Set(section.rows.map(row => String(row.cells[0])))].sort()
  const positions = new Map(dates.map((date, index) => [date, index]))
  const groups = new Map<string, Series>()
  const exploring = section.key.startsWith("explore-trend")
  for (const index of indices) {
    const column = section.columns[index]
    if (!column) return undefined
    for (const row of section.rows) {
      const position = positions.get(String(row.cells[0]))!
      const category = exploring ? row.cells.slice(1, index) : []
      const key = JSON.stringify([index, category])
      const group = groups.get(key) ?? {
        key, label: exploring ? category.map(value => value ?? "미상").join(" · ") : column.label, unit: column.unit,
        values: new Array<number | null>(dates.length),
      }
      if (position in group.values) return undefined
      group.values[position] = asNumber(row.cells[index])
      groups.set(key, group)
    }
  }
  if (groups.size === 0 || groups.size > maxPlottedSeries) return undefined
  return { dates, series: Array.from(groups.values()) }
}

const shortDate = (date: string) => date.length === 10 ? date.slice(5).replace("-", "/") : minuteFormat.format(new Date(date))

function plotScale(values: number[]) {
  const maximum = Math.max(0, ...values)
  const minimum = Math.min(0, ...values)
  const guess = Math.max((maximum - minimum) / 4, 1)
  const magnitude = Math.pow(10, Math.floor(Math.log10(guess)))
  const step = ([1, 2, 5, 10].find(value => value * magnitude >= guess) ?? 10) * magnitude
  const bottom = Math.floor(minimum / step) * step
  const top = Math.max(bottom + step, Math.ceil(maximum / step) * step)
  return { bottom, top, ticks: Array.from({ length: Math.round((top - bottom) / step) + 1 }, (_, index) => bottom + step * index) }
}

export function TimelineChart({ current, prior, title, holidays }: {
  current: Timeline, prior?: Timeline, title: string, holidays: Record<string, string>,
}) {
  const frame = useRef<HTMLDivElement>(null)
  const [width, setWidth] = useState(600)
  const [cursor, setCursor] = useState<number>()
  const [hovered, setHovered] = useState<number>()
  const dates = current.dates
  const alignedPrior = prior?.dates.length === dates.length && prior.series.some(series => series.values.some(value => value != null)) ? prior : undefined
  const count = dates.length
  const scale = useMemo(() => plotScale([...current.series, ...alignedPrior?.series ?? []]
    .flatMap(series => series.values.flatMap(value => value == null ? [] : [value]))), [current, alignedPrior])
  const lastObserved = useMemo(() => {
    for (let index = dates.length - 1; index >= 0; index--) {
      if (current.series.some(series => series.values[index] != null)) return index
    }
    return dates.length - 1
  }, [current, dates])
  useLayoutEffect(() => {
    const element = frame.current
    if (!element) return
    const observer = new ResizeObserver(([entry]) => {
      if (entry.contentRect.width > 0) setWidth(Math.floor(entry.contentRect.width))
    })
    observer.observe(element)
    return () => observer.disconnect()
  }, [])
  const active = Math.min(hovered ?? cursor ?? lastObserved, count - 1)
  const left = Math.max(30, numberText(scale.top).length * 7 + 12)
  const right = Math.max(left + 10, width - 22)
  const height = width < 460 ? 184 : 220
  const top = 13
  const bottom = height - 33
  const x = (index: number) => count < 2 ? (left + right) / 2 : left + index * (right - left) / (count - 1)
  const y = (value: number) => bottom - (value - scale.bottom) * (bottom - top) / (scale.top - scale.bottom)
  const units = [...new Set(current.series.map(series => series.unit).filter(Boolean))]
  const date = dates[active]
  const holiday = holidays[date]
  const firstSeries = current.series[0]
  const isSingle = current.series.length === 1
  const move = (delta: number) => {
    setHovered(undefined)
    setCursor(Math.max(0, Math.min(count - 1, active + delta)))
  }
  const pointFromPointer = (event: PointerEvent<SVGSVGElement>) => {
    const bounds = event.currentTarget.getBoundingClientRect()
    const offset = (event.clientX - bounds.left) * width / bounds.width
    return Math.max(0, Math.min(count - 1, Math.round((offset - left) * (count - 1) / (right - left))))
  }
  const tickCount = Math.max(2, Math.min(7, Math.floor((right - left) / 65) + 1, count))
  const timeTicks = Array.from(new Set(Array.from({ length: tickCount }, (_, index) => Math.round(index * (count - 1) / (tickCount - 1)))))
  const segments = (series: Series) => {
    const paths: Array<Array<[number, number]>> = []
    let path: Array<[number, number]> = []
    for (let index = 0; index < count; index++) {
      const value = series.values[index]
      if (value != null) {
        path.push([x(index), y(value)])
      } else if (path.length) {
        paths.push(path)
        path = []
      }
    }
    if (path.length) paths.push(path)
    return paths
  }
  const renderSeries = (series: Series, color: string, previous: boolean, fill: boolean) => {
    const paths = segments(series)
    const selectedValue = series.values[active]
    return <g key={series.key} color={color}>
      {paths.map((path, index) => {
        const coordinates = path.map(point => point.join(",")).join(" ")
        return <g key={index}>
          {fill && path.length > 1 && <polygon points={`${path[0][0]},${y(0)} ${coordinates} ${path[path.length - 1][0]},${y(0)}`}
            fill="currentColor" opacity=".095" />}
          {path.length === 1
            ? <circle cx={path[0][0]} cy={path[0][1]} r={previous ? 2.5 : 3} fill={previous ? "white" : "currentColor"} stroke="currentColor" />
            : <polyline points={coordinates} fill="none" stroke="currentColor" strokeWidth={previous ? 1.8 : 2.6}
              strokeDasharray={previous ? "5 5" : undefined} strokeLinejoin="round" strokeLinecap="round" />}
        </g>
      })}
      {selectedValue != null && <circle cx={x(active)} cy={y(selectedValue)} r={previous ? 3.2 : 4.2}
        fill={previous ? "white" : "currentColor"} stroke={previous ? "currentColor" : "white"} strokeWidth="1.5" />}
    </g>
  }
  return <figure className="admin-chart admin-timeline" aria-label={title + " 차트"}>
    <div className="admin-chart-readout">
      {isSingle ? <div>
        <span className="admin-small">{firstSeries.label}</span>
        <strong>{showCell(firstSeries.values[active] ?? null, firstSeries.unit)}</strong>
      </div> : <div className="admin-chart-legend">
        {current.series.map((series, index) => <span key={series.key}>
          <span className="admin-chart-key" style={{ backgroundColor: seriesColors[index] }} />
          {series.label} <strong>{showCell(series.values[active] ?? null, series.unit)}</strong>
        </span>)}
      </div>}
      <div className="admin-chart-date">
        <button type="button" aria-label="이전 시점" disabled={active === 0} onClick={() => move(-1)}><AdminIcon name="previous" size={15} /></button>
        <span>{showCell(date)}{holiday && <small>{holiday}</small>}</span>
        <button type="button" aria-label="다음 시점" disabled={active === count - 1} onClick={() => move(1)}><AdminIcon name="next" size={15} /></button>
      </div>
    </div>
    <div className="admin-chart-frame" ref={frame} tabIndex={0} role="group" aria-label="차트. 좌우 방향키로 시점을 옮겨 보세요"
      onKeyDown={event => {
        if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return
        event.preventDefault()
        if (event.key === "Home" || event.key === "End") {
          setHovered(undefined)
          setCursor(event.key === "Home" ? 0 : count - 1)
        } else move(event.key === "ArrowLeft" ? -1 : 1)
      }}>
      <svg width="100%" height={height} viewBox={`0 0 ${width} ${height}`} aria-hidden="true"
        onPointerMove={event => { if (event.pointerType === "mouse") setHovered(pointFromPointer(event)) }}
        onPointerLeave={() => setHovered(undefined)} onPointerDown={event => setCursor(pointFromPointer(event))}>
        {scale.ticks.map(tick => <g key={tick}>
          <line className="admin-chart-grid" x1={left} x2={right} y1={y(tick)} y2={y(tick)} />
          <text className="admin-chart-label" x={left - 9} y={y(tick) + 4} textAnchor="end">{numberText(tick)}</text>
        </g>)}
        {alignedPrior?.series.map((series, index) => {
          const match = current.series.findIndex(item => item.key === series.key)
          return renderSeries(series, seriesColors[(match < 0 ? index : match) % seriesColors.length], true, false)
        })}
        <line className="admin-chart-cursor" x1={x(active)} x2={x(active)} y1={top} y2={bottom} />
        {current.series.map((series, index) => renderSeries(series, seriesColors[index], false, isSingle))}
        {dates.map((time, index) => holidays[time] && <circle key={time} cx={x(index)} cy={bottom + 7} r="2.2" className="admin-chart-holiday" />)}
        {timeTicks.map(index => <text className="admin-chart-label" key={index}
          x={x(index)} y={height - 4} textAnchor={count === 1 ? "middle" : index === 0 ? "start" : index === count - 1 ? "end" : "middle"}>
          {shortDate(dates[index])}
        </text>)}
      </svg>
    </div>
    <output className="admin-visually-hidden">
      {showCell(date)} {holiday} {current.series.map(series => series.label + " " + showCell(series.values[active] ?? null, series.unit)).join(" · ")}
    </output>
    <figcaption className="admin-chart-caption">
      {units.length === 1 && <span>단위 {analyticsUnitText(units[0])}</span>}
      {alignedPrior && <div><span className="admin-chart-comparison-key" />직전 기간 {showCell(alignedPrior.dates[active])}
        {" · "}{alignedPrior.series.map(series => `${isSingle ? "" : series.label + " "}${showCell(series.values[active] ?? null, series.unit)}`).join(" · ")}
      </div>}
      {prior && !alignedPrior && <span>직전 기간 값은 표에서 확인할 수 있어요.</span>}
      {isSingle && firstSeries.values[active] == null && <span>이 시점에 집계된 값이 없어요.</span>}
    </figcaption>
  </figure>
}

type Bar = { label: string, value: number | null, comparison?: number | null, detail?: string }
export function HorizontalBars({ title, unit, bars }: { title: string, unit?: string | null, bars: Bar[] }) {
  const maximum = Math.max(1, ...bars.flatMap(bar => [bar.value ?? 0, bar.comparison ?? 0]))
  const hasComparison = bars.some(bar => bar.comparison != null)
  return <figure className="admin-chart admin-bars" aria-label={title + " 막대 차트"}>
    {hasComparison && <figcaption className="admin-chart-caption"><span><span className="admin-chart-comparison-key" />직전 기간</span></figcaption>}
    <ul>{bars.map((bar, index) => <li key={index}>
      <div className="admin-bar-heading"><span>{bar.label}</span><strong>{showCell(bar.value, unit)}</strong></div>
      <div className="admin-bar-track" data-comparison={hasComparison || undefined} aria-hidden="true">
        {bar.value != null && <span className="admin-bar-fill" style={{ width: `${Math.max(0, bar.value) * 100 / maximum}%` }} />}
        {bar.comparison != null && <span className="admin-bar-prior" style={{ width: `${Math.max(0, bar.comparison) * 100 / maximum}%` }} />}
      </div>
      {(bar.detail || bar.comparison != null) && <span className="admin-small">
        {[bar.detail, bar.comparison != null ? "직전 기간 " + showCell(bar.comparison, unit) : undefined].filter(Boolean).join(" · ")}
      </span>}
    </li>)}</ul>
  </figure>
}

export function categoricalBars(section: Section, index: number, previous?: Section): Bar[] | undefined {
  if (section.rows.length === 0 || section.rows.length > 12) return undefined
  const earlier = new Map(previous?.rows.map(row => [row.cells[0], asNumber(row.cells[index])]))
  return section.rows.map(row => ({
    label: String(showCell(row.cells[0], section.columns[0].unit)),
    value: asNumber(row.cells[index]),
    comparison: earlier.get(row.cells[0]),
    detail: section.key.startsWith("explore-funnel") && asNumber(row.cells[4]) != null
      ? "첫 단계 대비 " + showCell(row.cells[4], "%") : row.status ? statusLabel[row.status] : undefined,
  }))
}

export function recommendationBars(section: Section, previous?: Section): Bar[] | undefined {
  const row = section.rows.find(row => row.cells[0] === "전체")
  if (section.key !== "recommendation-travel" || !row || section.columns.slice(1, 4).filter(column => column.unit === "흐름").length !== 3) {
    return undefined
  }
  const baseline: Row | undefined = previous?.columns[1]?.unit === "흐름" ? previous.rows.find(item => item.cells[0] === "전체") : undefined
  return [1, 2, 3].map(index => ({
    label: section.columns[index].label,
    value: asNumber(row.cells[index]),
    comparison: asNumber(baseline?.cells[index]),
    detail: index > 1 && asNumber(row.cells[index === 2 ? 7 : 9]) != null
      ? "노출 대비 " + showCell(row.cells[index === 2 ? 7 : 9], "%") : undefined,
  }))
}
