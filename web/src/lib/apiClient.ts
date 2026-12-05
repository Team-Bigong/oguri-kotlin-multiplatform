import { webEnvironment } from "../config/env"
import type { AdminLoginResponse } from "../types/admin"

const ADMIN_ACCESS_TOKEN_STORAGE_KEY = "oguri_admin_access_token"
const ADMIN_AUTH_PATH = "/api/admin/v1/auth"
const CONTENT_TYPE_HEADER_NAME = "Content-Type"
const AUTHORIZATION_HEADER_NAME = "Authorization"
let adminSessionVersion = 0
let pendingSessionRestore: Promise<string | undefined> | undefined

const buildRequestUrl = (path: string): string => {
  const normalizedBase = webEnvironment.apiBaseUrl.replace(/\/$/, "")
  const normalizedPath = path.startsWith("/") ? path : `/${path}`
  return `${normalizedBase}${normalizedPath}`
}

export const getAdminAccessToken = (): string => {
  return sessionStorage.getItem(ADMIN_ACCESS_TOKEN_STORAGE_KEY) ?? ""
}

export const getAdminSessionVersion = (): number => adminSessionVersion

export const setAdminAccessToken = (accessToken: string): void => {
  sessionStorage.setItem(ADMIN_ACCESS_TOKEN_STORAGE_KEY, accessToken)
}

export const clearAdminAccessToken = (): void => {
  adminSessionVersion += 1
  pendingSessionRestore = undefined
  sessionStorage.removeItem(ADMIN_ACCESS_TOKEN_STORAGE_KEY)
}

export const ADMIN_SESSION_EXPIRED = "oguri-admin-session-expired"

export class ApiError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message)
  }
}

export function adminErrorText(error: unknown, fallback: string): string {
  if (!(error instanceof Error) || (error instanceof ApiError && error.status >= 500)) return fallback
  return /[가-힣]/.test(error.message) ? error.message : fallback
}

const request = async <TResponse>(
  path: string,
  options: RequestInit = {},
  includeAccessToken: boolean = true
): Promise<TResponse> => {
  const sessionVersion = adminSessionVersion
  let adminAccessToken = includeAccessToken ? getAdminAccessToken() : ""
  const requestHeaders: Record<string, string> = {
    [CONTENT_TYPE_HEADER_NAME]: "application/json",
    ...(options.headers as Record<string, string> | undefined)
  }
  if (includeAccessToken && adminAccessToken.length > 0) {
    requestHeaders[AUTHORIZATION_HEADER_NAME] = `Bearer ${adminAccessToken}`
  }

  const url = buildRequestUrl(path)
  const requestOptions = {
    ...options,
    headers: requestHeaders
  }
  let response = await fetch(url, requestOptions)

  if (response.status === 401 && adminAccessToken && sessionVersion === adminSessionVersion && !options.signal?.aborted) {
    const currentToken = getAdminAccessToken()
    const renewedToken = currentToken !== adminAccessToken
      ? currentToken
      : await restoreAdminSession().catch(() => undefined)
    if (renewedToken && sessionVersion === adminSessionVersion && !options.signal?.aborted) {
      adminAccessToken = renewedToken
      requestHeaders[AUTHORIZATION_HEADER_NAME] = `Bearer ${renewedToken}`
      void response.body?.cancel().catch(() => undefined)
      response = await fetch(url, requestOptions)
    }
  }

  if (!response.ok) {
    const errorBody = await response.text()
    if (response.status === 401 && adminAccessToken && sessionVersion === adminSessionVersion &&
        !options.signal?.aborted && getAdminAccessToken() === adminAccessToken) {
      clearAdminAccessToken()
      window.dispatchEvent(new Event(ADMIN_SESSION_EXPIRED))
    }
    let reason: string | undefined
    try {
      const error = JSON.parse(errorBody) as { message?: unknown, detail?: unknown } | null
      const detail = error?.detail ?? error?.message
      reason = typeof detail === "string" ? detail : undefined
    } catch {
      // HTTP errors can originate from a proxy without a JSON body.
    }
    throw new ApiError(response.status, reason ?? `HTTP ${response.status}`)
  }

  if (response.status === 204) {
    return undefined as TResponse
  }

  const responseBody = await response.text()
  if (responseBody.trim().length === 0) {
    return undefined as TResponse
  }

  const contentType = response.headers.get(CONTENT_TYPE_HEADER_NAME) ?? ""
  if (!contentType.toLowerCase().includes("application/json")) {
    return responseBody as TResponse
  }

  return JSON.parse(responseBody) as TResponse
}

const postAdminAuth = <TResponse>(route: string, body: unknown = {}): Promise<TResponse> =>
  request<TResponse>(ADMIN_AUTH_PATH + route, {
    method: "POST",
    credentials: "include",
    body: JSON.stringify(body)
  }, false)

export const restoreAdminSession = (): Promise<string | undefined> => {
  if (!pendingSessionRestore) {
    const sessionVersion = adminSessionVersion
    pendingSessionRestore = postAdminAuth<AdminLoginResponse | undefined>("/session")
      .then(session => {
        if (!session || sessionVersion !== adminSessionVersion) return undefined
        setAdminAccessToken(session.accessToken)
        return session.accessToken
      })
      .finally(() => {
        if (sessionVersion === adminSessionVersion) pendingSessionRestore = undefined
      })
  }
  return pendingSessionRestore
}

export const adminAuthApi = {
  login: (credentials: { username: string, password: string, rememberMe: boolean }): Promise<AdminLoginResponse> =>
    postAdminAuth("/login", credentials),
  logout: (): Promise<void> => postAdminAuth("/logout")
}

export const adminApiClient = {
  get: <TResponse>(path: string, signal?: AbortSignal): Promise<TResponse> => request<TResponse>(path, { signal }),
  post: <TResponse>(path: string, body: unknown, signal?: AbortSignal): Promise<TResponse> =>
    request<TResponse>(path, { method: "POST", body: JSON.stringify(body), signal }),
  put: <TResponse>(path: string, body: unknown): Promise<TResponse> =>
    request<TResponse>(path, { method: "PUT", body: JSON.stringify(body) }),
  delete: <TResponse>(path: string): Promise<TResponse> =>
    request<TResponse>(path, { method: "DELETE" })
}
