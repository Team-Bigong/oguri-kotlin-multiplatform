import { useEffect, useRef, useState } from "react"
import { adminApiClient, adminErrorText } from "../../../lib/apiClient"
import { interceptAdminLink, navigateAdmin } from "../adminRoute"
import { CommonFilters } from "./AnalyticsFilters"
import { SectionPanel } from "./AnalyticsFigures"
import { dateBefore, defaultRecentRange, displayedDates, downloadAnalyticsCsv, endpoint, environmentLabels, instantText, propertyLabels, recentRange, typeLabels } from "./analyticsModel"
import type { Dashboard, EventDefinition, Exploration, SavedDefinition, Segment, Step } from "./analyticsModel"

type Props = { query: URLSearchParams, href: (target: string, preserve?: boolean) => string, refresh: number, reportId?: string }
const defaultStep = (event: string): Step => ({event, conditions: {}})
const defaultSettings = (query: URLSearchParams): Exploration => ({
  type: "trend", steps: [{ event: query.get("event") ?? "app_foregrounded",
    conditions: query.get("property") && query.get("value") ? {[query.get("property")!]: query.get("value")!} : {} }],
  filters: { ...displayedDates(query), ...Object.fromEntries([...query].filter(([key]) => key in environmentLabels)) },
  unit: "events", interval: "day", observation: "24h", retention: "D7", segments: [],
})
const readExploration = (query: URLSearchParams): Exploration | undefined => {
  const value = query.get("analysis")
  if (!value || value.length > 8_000) return undefined
  try {
    const item = JSON.parse(value) as Exploration
    if (!(item.type in typeLabels) || !Array.isArray(item.steps) || item.steps.length < 1 || item.steps.length > 5 ||
      !Array.isArray(item.segments) || item.segments.length > 2 || !item.filters ||
      !item.steps.every(step => typeof step.event === "string" && step.conditions && typeof step.conditions === "object") ||
      !item.segments.every(segment => typeof segment.step?.event === "string" && segment.step.conditions &&
        typeof segment.minimumCount === "number")) return undefined
    return item
  } catch {
    return undefined
  }
}
const memberGroups: Segment[] = [
  { step: defaultStep("travel_created"), minimumCount: 1, daysFromStart: 7 },
  { step: defaultStep("travel_created"), minimumCount: 0, maximumCount: 0, daysFromStart: 7 },
]
const controls = {
  units: [["events", "이벤트 횟수"], ["members", "중복을 뺀 회원 수"], ["installations", "비회원 설치"], ["sessions", "확인된 세션"]],
  windows: [["session", "같은 세션"], ["24h", "24시간 이내"], ["7d", "7일 이내"]],
}

export function ReportPage({query, href, refresh, reportId}: Props) {
  const [definitions, setDefinitions] = useState<SavedDefinition<Exploration>[]>([])
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(true)
  const [retried, setRetried] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    setLoading(true)
    setError("")
    const path = endpoint + "/reports" + (reportId ? "/" + reportId : "")
    adminApiClient.get<SavedDefinition<Exploration>[] | SavedDefinition<Exploration>>(path, controller.signal)
      .then(result => { setDefinitions(Array.isArray(result) ? result : [result]); setLoading(false) })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return
        setError(adminErrorText(error, "리포트를 불러오지 못했어요."))
        setLoading(false)
      })
    return () => controller.abort()
  }, [reportId, refresh, retried])
  if (loading) return <p role="status">불러오는 중</p>
  if (error) return <p role="alert">{error} <button type="button" onClick={() => setRetried(value => value + 1)}>다시 시도</button></p>
  if (reportId && definitions[0]) return <ExplorationPage query={query} href={href} refresh={refresh} report={definitions[0]} />
  return <section className="admin-panel">
    <header><h2>리포트 목록</h2><a href={href("/admin/analytics/explore")} onClick={interceptAdminLink}>새 분석 시작</a></header>
    {definitions.length === 0 ? <p>아직 저장한 리포트가 없어요.</p> : <div className="admin-table-wrap">
      <table className="admin-table"><thead><tr><th>제목</th><th>분석 유형</th><th>기간</th><th>현황 고정</th><th>최근 수정</th></tr></thead>
        <tbody>{definitions.map(report => <tr key={report.id}>
          <th scope="row"><a href={href("/admin/analytics/reports/" + report.id, false)} onClick={interceptAdminLink}>{report.title}</a></th>
          <td>{typeLabels[report.definition.type]}</td>
          <td>{report.recentDays ? `최근 ${report.recentDays}일` : `${report.definition.filters.from} ~ ${report.definition.filters.to}`}</td>
          <td>{report.pinned ? "고정됨" : "—"}</td><td>{instantText(report.updatedAt)}</td>
        </tr>)}</tbody>
      </table>
    </div>}
  </section>
}

export function ExplorationPage({query, href, refresh, report}: Props & { report?: SavedDefinition<Exploration> }) {
  const [draft, setDraft] = useState<Exploration>(() => report?.definition ?? readExploration(query) ?? defaultSettings(query))
  const [definitions, setDefinitions] = useState<EventDefinition[]>([])
  const [savedSegments, setSavedSegments] = useState<SavedDefinition<Segment>[]>([])
  const [snapshot, setSnapshot] = useState<{ data: Dashboard, applied: Exploration, recentDays?: number }>()
  const [resultState, setResultState] = useState({ loading: false, error: "" })
  const [catalogError, setCatalogError] = useState("")
  const [catalogVersion, setCatalogVersion] = useState(0)
  const [saveState, setSaveState] = useState({ busy: false, error: "", message: "" })
  const [title, setTitle] = useState(report?.title ?? "")
  const [pinned, setPinned] = useState(report?.pinned ?? false)
  const [recentDays, setRecentDays] = useState(report?.recentDays ?? 0)
  const [segmentTitle, setSegmentTitle] = useState("")
  const [selectedSegment, setSelectedSegment] = useState("")
  const [formOpen, setFormOpen] = useState(false)
  const reportDialog = useRef<HTMLDialogElement>(null)
  const segmentDialog = useRef<HTMLDialogElement>(null)
  const queryController = useRef<AbortController>()
  const lastAnalysis = useRef(query.get("analysis"))
  const lastRefresh = useRef(refresh)
  const displayQuery = new URLSearchParams(query)
  if (report && recentRange(query) === undefined && !query.has("from") && !query.has("to")) {
    const filters = { ...report.definition.filters }
    if (report.recentDays) {
      const now = new Date()
      filters.from = dateBefore(report.recentDays, now)
      filters.to = dateBefore(1, now)
    }
    for (const [key, value] of Object.entries(filters)) {
      if (value == null) continue
      if (!displayQuery.has(key)) displayQuery.set(key, String(value))
    }
  }
  const dates = displayedDates(displayQuery)
  const selectedRecentDays = recentRange(displayQuery) ??
    (!displayQuery.has("from") && !displayQuery.has("to") ? defaultRecentRange : undefined)
  const appliedDefinition = (): Exploration => ({
    ...draft, filters: {
      ...draft.filters, ...dates, platform: displayQuery.get("platform") ?? undefined,
      comparison: displayQuery.get("comparison") === "true",
    } as Exploration["filters"],
  })
  const run = (
    applied = appliedDefinition(),
    options: { updateAddress: boolean, recentDays?: number } = { updateAddress: true, recentDays: selectedRecentDays },
  ) => {
    queryController.current?.abort()
    const controller = new AbortController()
    queryController.current = controller
    setResultState({ loading: true, error: "" })
    adminApiClient.post<Dashboard>(endpoint + "/explore", applied, controller.signal)
      .then(data => {
        if (controller.signal.aborted) return
        setSnapshot({ data, applied, recentDays: options.recentDays })
        setResultState({ loading: false, error: "" })
        if (!report && options.updateAddress) {
          const configuration = JSON.stringify(applied)
          if (configuration !== query.get("analysis")) {
            lastAnalysis.current = configuration
            navigateAdmin(href("?" + new URLSearchParams({ analysis: configuration })))
          }
        }
      }).catch((error: unknown) => {
        if (controller.signal.aborted) return
        setResultState({ loading: false, error: adminErrorText(error, "분석 결과를 불러오지 못했어요.") })
      })
  }
  useEffect(() => {
    const controller = new AbortController()
    setCatalogError("")
    Promise.all([
      adminApiClient.get<EventDefinition[]>(endpoint + "/dictionary", controller.signal),
      adminApiClient.get<SavedDefinition<Segment>[]>(endpoint + "/segments", controller.signal),
    ]).then(([catalog, segments]) => { setDefinitions(catalog); setSavedSegments(segments) })
      .catch(() => { if (!controller.signal.aborted) setCatalogError("이벤트 목록과 저장한 비교 그룹을 불러오지 못했어요.") })
    return () => controller.abort()
  }, [catalogVersion])
  useEffect(() => {
    if (report || query.has("event") || query.has("analysis")) {
      run(appliedDefinition(), { updateAddress: !query.has("analysis"), recentDays: selectedRecentDays })
    }
    return () => queryController.current?.abort()
    // The result is refreshed explicitly when the draft changes.
  }, [])
  useEffect(() => {
    const serialized = query.get("analysis")
    if (report || serialized === lastAnalysis.current) return
    lastAnalysis.current = serialized
    const restored = readExploration(query)
    if (restored) {
      setDraft(restored)
      run({ ...restored, filters: { ...restored.filters, ...dates } }, { updateAddress: false, recentDays: selectedRecentDays })
    } else {
      queryController.current?.abort()
      setDraft(defaultSettings(query))
      setSnapshot(undefined)
      setResultState({ loading: false, error: "" })
    }
  }, [query.get("analysis"), report])
  useEffect(() => {
    if (lastRefresh.current !== refresh) {
      lastRefresh.current = refresh
      const recentDays = snapshot ? snapshot.recentDays : selectedRecentDays
      const applied = snapshot?.applied ?? appliedDefinition()
      const now = new Date()
      const filters = recentDays === undefined ? applied.filters
        : { ...applied.filters, from: dateBefore(recentDays, now), to: dateBefore(1, now) }
      run({ ...applied, filters }, { updateAddress: false, recentDays })
    }
  }, [refresh])
  const changeType = (type: string) => {
    const needed = ["funnel", "retention"].includes(type) ? 2 : 1
    const steps = draft.steps.slice(0, needed)
    while (steps.length < needed) steps.push(defaultStep("screen_viewed"))
    setDraft({...draft, type, steps, unit: type === "trend" ? "events" : type === "path" ? "sessions" : "members",
      dimension: undefined, segments: []})
  }
  const useRetention = (kind: "register" | "travel" | "groups") => {
    setDraft({...draft, type: "retention", unit: "members", dimension: undefined, retention: kind === "groups" ? "D30" : "D7",
      steps: kind === "travel" ? [defaultStep("travel_created"), defaultStep("travel_displayed")]
        : [defaultStep("member_registered"), defaultStep("app_foregrounded")], segments: kind === "groups" ? memberGroups : []})
  }
  const setStep = (index: number, step: Step) => setDraft(item => ({ ...item,
    steps: item.steps.map((value, position) => position === index ? step : value), dimension: undefined }))
  const move = (index: number, distance: number) => setDraft(item => {
    const steps = [...item.steps]
    ;[steps[index], steps[index + distance]] = [steps[index + distance], steps[index]]
    return { ...item, steps }
  })
  const saveReport = async (duplicate: boolean) => {
    setSaveState({busy: true, error: "", message: ""})
    try {
      const body = { title, pinned, definition: appliedDefinition(), recentDays: recentDays || null }
      const path = endpoint + "/reports" + (report && !duplicate ? "/" + report.id : "")
      const saved = report && !duplicate ? await adminApiClient.put<SavedDefinition<Exploration>>(path, body)
        : await adminApiClient.post<SavedDefinition<Exploration>>(path, body)
      reportDialog.current?.close()
      setSaveState({busy: false, error: "", message: "리포트를 저장했어요."})
      navigateAdmin(href("/admin/analytics/reports/" + saved.id, false))
    } catch (error) {
      setSaveState({busy: false, error: adminErrorText(error, "리포트를 저장하지 못했어요. 다시 시도해 주세요."), message: ""})
    }
  }
  const saveSegment = async () => {
    setSaveState({busy: true, error: "", message: ""})
    try {
      const body = { title: segmentTitle, definition: draft.segments[0] }
      if (selectedSegment) await adminApiClient.put(endpoint + "/segments/" + selectedSegment, body)
      else await adminApiClient.post(endpoint + "/segments", body)
      setCatalogVersion(value => value + 1)
      setSaveState({busy: false, error: "", message: "비교 그룹을 저장했어요."})
      segmentDialog.current?.close()
    } catch (error) {
      setSaveState({busy: false, error: adminErrorText(error, "비교 그룹을 저장하지 못했어요. 다시 시도해 주세요."), message: ""})
    }
  }
  const patchSegment = (index: number, segment: Segment) => setDraft(value => ({...value,
    segments: value.segments.map((item, position) => index === position ? segment : item)}))
  const shared = draft.steps.map(step => definitions.find(item => item.name === step.event)?.properties ?? [])
    .reduce((all, properties) => all.filter(property => properties.includes(property)), definitions.flatMap(item => item.properties))
  return <>
    {report && <section className="admin-panel"><h2>{report.title}</h2><p className="admin-small">
      {report.recentDays ? `최근 ${report.recentDays}일` : "선택한 날짜로 고정"} · 집계 기준 버전 {report.definitionVersion}
      {report.definitionVersion !== 1 && " · 분석에는 현재 집계 기준인 버전 1을 적용해요."}{report.pinned && " · 현황에 고정됨"}
    </p></section>}
    <CommonFilters page="explore" query={displayQuery} href={href} />
    <div className="admin-tabs admin-segments" role="group" aria-label="분석 방식">
      {Object.entries(typeLabels).map(([type, title]) => <button type="button" aria-pressed={type === draft.type} key={type}
        onClick={() => changeType(type)}>{title}</button>)}
    </div>
    {catalogError && <p role="alert">{catalogError} <button type="button" onClick={() => setCatalogVersion(value => value + 1)}>다시 시도</button></p>}
    <div className="admin-workspace">
      <section className="admin-panel">
        <header><h2>분석 조건</h2><button className="admin-explore-toggle" type="button" aria-expanded={formOpen}
          aria-controls="admin-explore-settings" onClick={() => setFormOpen(value => !value)}>{formOpen ? "조건 접기" : "조건 펼치기"}</button></header>
        <form id="admin-explore-settings" className={`admin-stack ${formOpen ? "is-expanded" : ""}`}
          onInvalid={() => setFormOpen(true)} onSubmit={event => {
            event.preventDefault()
            run()
          }}>
          {draft.type === "retention" && <div className="admin-actions">
            <button type="button" onClick={() => useRetention("register")}>가입 후 앱 다시 사용</button>
            <button type="button" onClick={() => useRetention("travel")}>같은 여행 다시 열기</button>
            <button type="button" onClick={() => useRetention("groups")}>가입 후 7일 내 여행 생성 여부 비교</button>
          </div>}
          {draft.steps.map((step, index) => <fieldset className="admin-stack" key={index}><legend>
            {draft.type === "retention" ? index === 0 ? "시작 이벤트" : "재방문으로 셀 이벤트" : `이벤트 ${index + 1}`}
          </legend>
            <StepFields definitions={definitions} step={step} update={next => setStep(index, next)} />
            {(draft.type === "trend" || draft.type === "funnel") && <div className="admin-actions">
              {draft.type === "funnel" && <><button type="button" disabled={index === 0} onClick={() => move(index, -1)} aria-label={`${index + 1}단계 위로`}>위로</button>
                <button type="button" disabled={index === draft.steps.length - 1} onClick={() => move(index, 1)} aria-label={`${index + 1}단계 아래로`}>아래로</button></>}
              <button type="button" disabled={draft.steps.length <= (draft.type === "funnel" ? 2 : 1)}
                onClick={() => setDraft(value => ({...value, steps: value.steps.filter((_, position) => position !== index)}))}>삭제</button>
            </div>}
          </fieldset>)}
          {["trend", "funnel"].includes(draft.type) && draft.steps.length < 5 &&
            <button type="button" onClick={() => setDraft(value => ({...value, steps: [...value.steps, defaultStep("screen_viewed")]}))}>이벤트 추가</button>}
          {draft.type !== "path" && <label>집계 단위<select value={draft.unit} onChange={event => setDraft({...draft, unit: event.target.value})}>
            {controls.units.filter(([key]) => draft.type === "trend" || (key !== "events" && (draft.type !== "retention" || key !== "sessions")))
              .map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>}
          {draft.type === "trend" && <>
            <label>집계 주기<select value={draft.interval} onChange={event => setDraft({...draft, interval: event.target.value})}>
              <option value="day">일별</option><option value="week">주별</option></select></label>
            <label>분류 기준<select value={draft.dimension ?? ""} onChange={event => setDraft({...draft, dimension: event.target.value || undefined})}>
              <option value="">전체</option>{Object.entries({...environmentLabels,
                ...Object.fromEntries([...new Set(shared)].map(key => [key, propertyLabels[key] ?? key]))}).map(([key, label]) =>
                <option key={key} value={key}>{label}</option>)}</select></label>
          </>}
          {draft.type === "funnel" && <label>첫 단계부터 확인할 범위<select value={draft.observation} onChange={event => setDraft({...draft, observation: event.target.value})}>
            {controls.windows.map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>}
          {draft.type === "retention" && <label>재방문 기준<select value={draft.retention} onChange={event => setDraft({...draft, retention: event.target.value})}>
            {["D1", "D7", "D30", "D7-D30"].map(value => <option key={value} value={value}>
              {value === "D7-D30" ? "7~30일 사이 한 번 이상 (D7~D30)" : `${value.slice(1)}일 뒤 (${value})`}
            </option>)}</select></label>}
          <details className="admin-explore-advanced" open={Object.keys(draft.filters).some(key => key !== "platform" && key in environmentLabels && Boolean(draft.filters[key])) || undefined}>
            <summary>기기·유입 필터</summary>
            <div className="admin-stack">
          {Object.entries(environmentLabels).filter(([key]) => key !== "platform").map(([key, label]) => <label key={key}>{label}
            <input value={String(draft.filters[key] ?? "")} maxLength={64}
              onChange={event => setDraft(value => ({...value, filters: {...value.filters, [key]: event.target.value || undefined} as Exploration["filters"]}))} />
          </label>)}
            </div>
          </details>
          {draft.segments.map((segment, index) => <fieldset className="admin-stack" key={index}>
            <legend>비교 그룹 {index + 1}</legend>
            <StepFields definitions={definitions} step={segment.step} update={step => patchSegment(index, {...segment, step})} />
            <label>최소 행동 횟수<input type="number" min={0} max={500} value={segment.minimumCount}
              onChange={event => patchSegment(index, {...segment, minimumCount: Number(event.target.value)})} /></label>
            <label>최대 행동 횟수<input type="number" min={segment.minimumCount} max={500} value={segment.maximumCount ?? ""}
              onChange={event => patchSegment(index, {...segment, maximumCount: event.target.value ? Number(event.target.value) : undefined})} /></label>
            {draft.type === "retention" && <label>첫 이벤트 후 행동을 확인할 일수<input type="number" min="1" max="30" value={segment.daysFromStart ?? ""}
              onChange={event => patchSegment(index, {...segment, daysFromStart: event.target.value ? Number(event.target.value) : undefined})} /></label>}
            <button type="button" onClick={() => setDraft(value => ({...value, segments: value.segments.filter((_, position) => position !== index)}))}>비교 그룹 빼기</button>
          </fieldset>)}
          {draft.segments.length < 2 && <>
            <button type="button" onClick={() => setDraft(value => ({...value, segments: [...value.segments,
              {step: defaultStep("travel_created"), minimumCount: 1}]}))}>비교 그룹 추가</button>
            {savedSegments.length > 0 && <label>저장한 비교 그룹<select value="" onChange={event => {
              const group = savedSegments.find(item => item.id === event.target.value)
              if (group) setDraft(value => ({...value, segments: [...value.segments, group.definition]}))
            }}><option value="">선택</option>{savedSegments.filter(item => draft.type === "retention" || !item.definition.daysFromStart)
              .map(item => <option value={item.id} key={item.id}>{item.title}</option>)}</select></label>}
          </>}
          {draft.segments.length > 0 && <button type="button" onClick={() => {
            setSaveState({busy: false, error: "", message: ""}); segmentDialog.current?.showModal()
          }}>첫 번째 비교 그룹 저장</button>}
          <button className="admin-primary admin-run-analysis" type="submit" disabled={definitions.length === 0 || resultState.loading}>
            {resultState.loading ? "분석 중" : "분석하기"}
          </button>
        </form>
      </section>
      <div className="admin-sections">
        <section className="admin-panel">
          <header><h2>분석 결과</h2><div className="admin-actions">
            <button type="button" onClick={() => {setSaveState({busy: false, error: "", message: ""}); reportDialog.current?.showModal()}}>
              {report ? "리포트 수정·복사" : "리포트 저장"}
            </button>
            {snapshot && <button type="button" onClick={() => downloadAnalyticsCsv(snapshot.data, snapshot.applied)}>CSV 다운로드</button>}
          </div></header>
          {saveState.message && <p role="status">{saveState.message}</p>}
          {resultState.loading && <p role="status">불러오는 중</p>}
          {resultState.error && <p role="alert">{resultState.error} <button type="button" onClick={() => run()}>다시 시도</button></p>}
          {!snapshot && !resultState.loading && !resultState.error && <div className="admin-empty admin-explore-empty">
            <p>분석 조건을 고른 뒤 실행하면 결과를 볼 수 있어요.</p>
            <button type="submit" form="admin-explore-settings" className="admin-primary" disabled={definitions.length === 0}>이 조건으로 분석하기</button>
          </div>}
          {snapshot && <p className="admin-small">{snapshot.data.window.from} ~ {snapshot.data.window.to} · 한국 시간 · 집계 시각 {instantText(snapshot.data.window.generatedAt)}</p>}
        </section>
        {snapshot?.data.sections.map(section => <SectionPanel key={section.key} section={section} href={href}
          previous={snapshot.data.comparison?.sections.find(item => item.key === section.key)} rangeStart={snapshot.data.window.from}
          column={section.key.startsWith("explore-funnel") ? 1 : undefined} />)}
      </div>
    </div>
    <dialog className="admin-form-dialog" ref={reportDialog} aria-labelledby="report-dialog-title">
      <h2 id="report-dialog-title">리포트 저장</h2>
      <form className="admin-stack" onSubmit={event => {event.preventDefault(); void saveReport(false)}}>
        <label>제목<input value={title} onChange={event => setTitle(event.target.value)} maxLength={120} required /></label>
        <label>기간<select value={recentDays ? "recent" : "fixed"} onChange={event => setRecentDays(event.target.value === "fixed" ? 0 : 30)}>
          <option value="fixed">선택한 날짜로 고정</option><option value="recent">열 때마다 최근 기간 보기</option></select></label>
        {recentDays > 0 && <label>볼 기간 (일)<input type="number" min="1" max="90" value={recentDays} onChange={event => setRecentDays(Number(event.target.value))} /></label>}
        <label><span><input type="checkbox" checked={pinned} onChange={event => setPinned(event.target.checked)} /> 현황에 고정</span></label>
        {saveState.error && <p role="alert">{saveState.error}</p>}
        <div className="admin-actions">
          <button type="submit" disabled={saveState.busy}>저장</button>
          {report && <button type="button" disabled={saveState.busy || !title.trim()} onClick={() => void saveReport(true)}>복사본으로 저장</button>}
          <button type="button" disabled={saveState.busy} onClick={() => reportDialog.current?.close()}>닫기</button>
        </div>
      </form>
    </dialog>
    <dialog className="admin-form-dialog" ref={segmentDialog} aria-labelledby="segment-dialog-title">
      <h2 id="segment-dialog-title">비교 그룹 저장</h2>
      <form className="admin-stack" onSubmit={event => {event.preventDefault(); void saveSegment()}}>
        <label>저장할 그룹<select value={selectedSegment} onChange={event => {
          setSelectedSegment(event.target.value)
          setSegmentTitle(savedSegments.find(item => item.id === event.target.value)?.title ?? "")
        }}><option value="">새 비교 그룹</option>{savedSegments.map(item => <option key={item.id} value={item.id}>{item.title}</option>)}</select></label>
        <label>이름<input maxLength={120} required value={segmentTitle} onChange={event => setSegmentTitle(event.target.value)} /></label>
        {saveState.error && <p role="alert">{saveState.error}</p>}
        <div className="admin-actions"><button type="submit" disabled={saveState.busy}>저장</button>
          <button type="button" disabled={saveState.busy} onClick={() => segmentDialog.current?.close()}>닫기</button></div>
      </form>
    </dialog>
  </>
}

function StepFields({definitions, step, update}: { definitions: EventDefinition[], step: Step, update: (step: Step) => void }) {
  const properties = definitions.find(item => item.name === step.event)?.properties ?? []
  const [selectedProperty, setSelectedProperty] = useState<string>()
  const property = selectedProperty ?? Object.keys(step.conditions)[0] ?? ""
  return <>
    <label>이벤트<select value={step.event} onChange={event => {setSelectedProperty(undefined); update(defaultStep(event.target.value))}}>
      {!definitions.some(item => item.name === step.event) && <option value={step.event}>{step.event}</option>}
      {definitions.map(item => <option key={item.name} value={item.name}>{item.label}</option>)}
    </select></label>
    {properties.length > 0 && <label>이벤트 속성<select value={properties.includes(property) ? property : ""} onChange={event => {
      setSelectedProperty(event.target.value)
      update({...step, conditions: {}})
    }}><option value="">전체</option>{properties.map(key => <option value={key} key={key}>{propertyLabels[key] ?? key}</option>)}</select></label>}
    {property && properties.includes(property) && <label>속성값<input required maxLength={64} value={step.conditions[property] ?? ""}
      onChange={event => update({...step, conditions: event.target.value ? {[property]: event.target.value} : {}})} /></label>}
  </>
}
