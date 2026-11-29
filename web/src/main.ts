import { enableWebsiteAnalytics } from "./features/acquisition/websiteAnalytics"
import { resolveIsAdminPath } from "./features/routing/pathResolver"

const isAdminPath = resolveIsAdminPath()
const officialHome = document.querySelector<HTMLTemplateElement>("#official-home")!

function reloadIfSurfaceChanged(): void {
  if (resolveIsAdminPath() !== isAdminPath) window.location.reload()
}

window.addEventListener("hashchange", reloadIfSurfaceChanged)
window.addEventListener("popstate", reloadIfSurfaceChanged)

if (isAdminPath) {
  officialHome.remove()
  void import("./features/admin/mountAdmin").then(({ mountAdmin }) => mountAdmin())
} else {
  officialHome.replaceWith(document.importNode(officialHome.content, true))

  for (const link of document.querySelectorAll<HTMLAnchorElement>(".stores a.store")) {
    const isPlayStore = link.hostname === "play.google.com"
    link.dataset.analyticsStore = isPlayStore ? "PLAY" : "APPSTORE"
    const configuredUrl = isPlayStore ? import.meta.env.VITE_PLAY_STORE_URL : import.meta.env.VITE_APP_STORE_URL
    if (configuredUrl?.trim()) link.href = configuredUrl
  }
  enableWebsiteAnalytics("official")

  document.getElementById(window.location.hash.slice(1))?.scrollIntoView()
}
