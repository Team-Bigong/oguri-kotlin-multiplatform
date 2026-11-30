import { useEffect, useRef, useState } from "react"
import { adminApiClient, adminErrorText } from "../../../lib/apiClient"
import { navigateAdmin } from "../adminRoute"
import { endpoint } from "./analyticsModel"
import type { Campaign } from "./analyticsModel"

const blankCampaign: Campaign = { code: "", name: "", source: "", medium: "" }
const tabs = [["installations", "앱 설치"], ["sessions", "앱 세션 유입"], ["web", "웹 방문·스토어"]]
const campaignFields = [
  ["name", "캠페인 이름"], ["source", "유입 출처"], ["medium", "매체"], ["code", "캠페인 코드"],
  ["androidStoreUrl", "Google Play 링크"], ["iosStoreUrl", "App Store 링크"],
] as const
type StoreReport = { store: string, reportDate: string, campaignCode: string, firstDownloads: number }

export function AcquisitionControls({query, href, reload}: {
  query: URLSearchParams, href: (path: string) => string, reload: () => void,
}) {
  const [campaigns, setCampaigns] = useState<Campaign[]>([])
  const [state, setState] = useState({ busy: false, message: "", error: false })
  const [listError, setListError] = useState(false)
  const [campaign, setCampaign] = useState(blankCampaign)
  const [editedCode, setEditedCode] = useState<string>()
  const [reportText, setReportText] = useState("")
  const [preview, setPreview] = useState<StoreReport[]>([])
  const campaignDialog = useRef<HTMLDialogElement>(null)
  const storeDialog = useRef<HTMLDialogElement>(null)
  const tab = query.get("acquisition") ?? "installations"
  const setQuery = (values: Record<string, string>) => navigateAdmin(href("?" + new URLSearchParams(values)))
  const getCampaigns = (signal?: AbortSignal) => {
    setListError(false)
    return adminApiClient.get<Campaign[]>(endpoint + "/campaigns", signal).then(setCampaigns)
      .catch(() => { if (!signal?.aborted) setListError(true) })
  }
  useEffect(() => {
    const signal = new AbortController()
    void getCampaigns(signal.signal)
    return () => signal.abort()
  }, [])

  const submit = async (action: () => Promise<unknown>, success: string, failure: string) => {
    setState({ busy: true, message: "", error: false })
    try {
      await action()
      setState({ busy: false, message: success, error: false })
      reload()
    } catch (error) {
      setState({ busy: false, message: adminErrorText(error, failure), error: true })
    }
  }
  return <>
    <div className="admin-tabs" aria-label="유입 보기" role="group">
      {tabs.map(([key, label]) => <button type="button" key={key} aria-pressed={tab === key} onClick={() => setQuery({ acquisition: key })}>{label}</button>)}
    </div>
    <div className="admin-filters">
      <label>유입 출처<select value={query.get("source") ?? ""} onChange={event => setQuery({ source: event.target.value })}>
        <option value="">전체</option>{[...new Set(campaigns.map(item => item.source))].map(value => <option key={value}>{value}</option>)}
      </select></label>
      <label>매체<select value={query.get("medium") ?? ""} onChange={event => setQuery({ medium: event.target.value })}>
        <option value="">전체</option>{[...new Set(campaigns.map(item => item.medium))].map(value => <option key={value}>{value}</option>)}
      </select></label>
      <label>캠페인<select value={query.get("campaign") ?? ""} onChange={event => setQuery({ campaign: event.target.value })}>
        <option value="">전체</option>{campaigns.map(item => <option key={item.code} value={item.code}>{item.name}</option>)}
      </select></label>
      {tab !== "sessions" && <label>스토어<select value={query.get("store") ?? ""} onChange={event => setQuery({ store: event.target.value })}>
        <option value="">전체</option><option value="PLAY">Google Play</option><option value="APPSTORE">App Store</option>
      </select></label>}
      {tab === "web" && <label>페이지<select value={query.get("page") ?? ""} onChange={event => setQuery({ page: event.target.value })}>
        <option value="">전체</option><option value="official">공식 사이트</option><option value="invite">여행 초대 페이지</option>
      </select></label>}
      <button type="button" onClick={() => { setState({ busy: false, message: "", error: false }); campaignDialog.current?.showModal() }}>캠페인 관리</button>
      <button type="button" onClick={() => { setState({ busy: false, message: "", error: false }); storeDialog.current?.showModal() }}>다운로드 집계 가져오기</button>
      {listError && <button type="button" onClick={() => void getCampaigns()}>캠페인 다시 불러오기</button>}
    </div>
    <dialog className="admin-form-dialog" ref={campaignDialog} aria-labelledby="campaign-dialog-title">
      <h2 id="campaign-dialog-title">캠페인 관리</h2>
      <form className="admin-stack" onSubmit={event => {
        event.preventDefault()
        const payload = { ...campaign, androidStoreUrl: campaign.androidStoreUrl || null, iosStoreUrl: campaign.iosStoreUrl || null }
        void submit(async () => {
          if (editedCode) await adminApiClient.put(endpoint + "/campaigns/" + editedCode, payload)
          else await adminApiClient.post(endpoint + "/campaigns", payload)
          setEditedCode(campaign.code)
          await getCampaigns()
        }, "캠페인을 저장했어요.", "캠페인을 저장하지 못했어요. 다시 시도해 주세요.")
      }}>
        <label>캠페인 선택<select value={editedCode ?? ""} onChange={event => {
          const chosen = campaigns.find(item => item.code === event.target.value)
          setEditedCode(chosen?.code)
          setCampaign(chosen ?? blankCampaign)
        }}><option value="">새 캠페인</option>{campaigns.map(item => <option key={item.code} value={item.code}>{item.name}</option>)}</select></label>
        {campaignFields.map(([field, label]) => <label key={field}>{label}
          <input value={campaign[field] ?? ""} required={!field.endsWith("Url")} disabled={field === "code" && !!editedCode}
            type={field.endsWith("Url") ? "url" : "text"}
            pattern={["source", "medium", "code"].includes(field) ? "[a-z0-9][a-z0-9_\\-]{0,63}" : undefined}
            onChange={event => setCampaign(value => ({...value, [field]: event.target.value}))} />
        </label>)}
        {state.message && <p role={state.error ? "alert" : "status"}>{state.message}</p>}
        <div className="admin-actions"><button type="submit" disabled={state.busy}>캠페인 저장</button>
          <button type="button" disabled={state.busy} onClick={() => campaignDialog.current?.close()}>닫기</button></div>
      </form>
    </dialog>
    <dialog className="admin-form-dialog" ref={storeDialog} aria-labelledby="store-dialog-title">
      <h2 id="store-dialog-title">스토어 다운로드 집계 가져오기</h2>
      <div className="admin-stack">
        <label>다운로드 집계<textarea rows={6} value={reportText} onChange={event => { setReportText(event.target.value); setPreview([]) }}
          aria-describedby="store-format" /></label>
        <p className="admin-small" id="store-format">한 줄에 스토어 코드(PLAY 또는 APPSTORE), 날짜(YYYY-MM-DD), 캠페인 코드, 첫 다운로드 수를 쉼표로 나눠 입력해 주세요.</p>
        <button type="button" disabled={state.busy} onClick={() => {
          const rows = reportText.trim().split(/\r?\n/).map(line => line.split(",").map(value => value.trim()))
          if (rows.length > 500) {
            setState({ busy: false, message: "한 번에 최대 500줄까지 가져올 수 있어요.", error: true })
            return
          }
          if (rows.some(([store, reportDate, code, count, extra]) => extra !== undefined ||
            !["PLAY", "APPSTORE"].includes(store) || !/^\d{4}-\d{2}-\d{2}$/.test(reportDate ?? "") ||
            !campaigns.some(item => item.code === code) || !/^\d+$/.test(count ?? "") || !Number.isSafeInteger(Number(count)))) {
            setState({ busy: false, message: "스토어 코드, 날짜 형식, 캠페인 코드와 다운로드 수를 확인해 주세요.", error: true })
            return
          }
          setPreview(rows.map(([store, reportDate, campaignCode, count]) => ({ store, reportDate, campaignCode, firstDownloads: Number(count) })))
          setState({ busy: false, message: "", error: false })
        }}>가져올 집계 미리 보기</button>
        {preview.length > 0 && <div className="admin-table-wrap">
          <table className="admin-table"><thead><tr><th>스토어</th><th>스토어 집계일</th><th>캠페인 코드</th><th>첫 다운로드</th></tr></thead>
            <tbody>{preview.map((row, index) => <tr key={index}><td>{row.store}</td><td>{row.reportDate}</td><td>{row.campaignCode}</td><td>{row.firstDownloads}</td></tr>)}</tbody>
          </table>
        </div>}
        {state.message && <p role={state.error ? "alert" : "status"}>{state.message}</p>}
        <div className="admin-actions"><button type="button" disabled={state.busy || preview.length === 0} onClick={() =>
          void submit(async () => { await adminApiClient.post(endpoint + "/acquisition/store-reports", preview); setPreview([]) },
            "스토어 다운로드 집계를 반영했어요.", "스토어 집계를 반영하지 못했어요. 다시 시도해 주세요.")}>집계 반영</button>
          <button type="button" disabled={state.busy} onClick={() => storeDialog.current?.close()}>닫기</button></div>
      </div>
    </dialog>
  </>
}
