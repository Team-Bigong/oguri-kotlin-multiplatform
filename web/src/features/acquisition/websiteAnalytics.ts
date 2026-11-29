type Page = "official" | "invite"
type Store = "PLAY" | "APPSTORE"
type Campaign = {
  source: string
  medium: string
  campaign: string
}
type CampaignLinks = { code: string, androidStoreUrl?: string | null, iosStoreUrl?: string | null }

const token = /^[a-z0-9][a-z0-9_-]{0,63}$/
const api = (import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/$/, "")

const campaignFromUrl = (): Campaign | undefined => {
  const query = new URLSearchParams(window.location.search)
  const values = ["utm_source", "utm_medium", "utm_campaign"].map(key => query.getAll(key))
  if (values.some(value => value.length !== 1 || !token.test(value[0]))) return
  return { source: values[0][0], medium: values[1][0], campaign: values[2][0] }
}

let visitKey: { page: Page, id: string } | undefined

export function enableWebsiteAnalytics(page: Page) {
  if (!api || !window.crypto.randomUUID) return () => {}
  const campaign = campaignFromUrl()
  const firstView = visitKey?.page !== page
  if (firstView) visitKey = { page, id: window.crypto.randomUUID() }
  const pageId = visitKey!.id
  const controller = new AbortController()
  const send = (name: string, store?: Store) => {
    const payload = { eventId: window.crypto.randomUUID(), name, page, pageId, store, ...campaign }
    void fetch(api + "/api/v1/analytics/web-events", {
      method: "POST", headers: { "Content-Type": "text/plain;charset=UTF-8" }, body: JSON.stringify(payload),
      keepalive: true, credentials: "omit", referrerPolicy: "no-referrer",
    }).catch(() => {})
  }
  if (firstView) send("web_landing_viewed")
  const trackLink = (event: MouseEvent) => {
    if (event.type === "auxclick" && event.button !== 1) return
    const store = event.target instanceof Element
      ? event.target.closest<HTMLAnchorElement>("a[data-analytics-store]")?.dataset.analyticsStore
      : undefined
    if (store === "PLAY" || store === "APPSTORE") send("web_store_link_clicked", store)
  }
  document.addEventListener("click", trackLink, true)
  document.addEventListener("auxclick", trackLink, true)
  if (campaign) {
    const params = new URLSearchParams({ source: campaign.source, medium: campaign.medium, code: campaign.campaign })
    void fetch(api + "/api/v1/analytics/campaign?" + params, {
      signal: controller.signal, credentials: "omit", referrerPolicy: "no-referrer",
    }).then(async response => {
      if (!response.ok) return
      const links = await response.json() as CampaignLinks
      if (controller.signal.aborted || links.code !== campaign.campaign) return
      for (const [store, url] of [["PLAY", links.androidStoreUrl], ["APPSTORE", links.iosStoreUrl]]) {
        if (!url) continue
        const destination = new URL(url)
        const expectedHost = store === "PLAY" ? "play.google.com" : "apps.apple.com"
        if (destination.protocol !== "https:" || destination.host !== expectedHost) continue
        if (store === "PLAY") destination.searchParams.set("referrer", campaignParameters(campaign).toString())
        document.querySelectorAll<HTMLAnchorElement>(`a[data-analytics-store="${store}"]`).forEach(anchor => {
          anchor.href = destination.toString()
        })
      }
    }).catch(() => {})
  }
  return () => {
    controller.abort()
    document.removeEventListener("click", trackLink, true)
    document.removeEventListener("auxclick", trackLink, true)
  }
}

function campaignParameters(campaign: Campaign): URLSearchParams {
  return new URLSearchParams({ utm_source: campaign.source, utm_medium: campaign.medium, utm_campaign: campaign.campaign })
}

export function appendInviteCampaign(url: string): string {
  const campaign = campaignFromUrl()
  if (!campaign) return url
  const target = new URL(url)
  campaignParameters(campaign).forEach((value, key) => target.searchParams.set(key, value))
  return target.toString()
}
