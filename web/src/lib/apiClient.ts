import { webEnvironment } from "../config/env"

const ADMIN_ACCESS_TOKEN_STORAGE_KEY = "oguri_admin_access_token"
const CONTENT_TYPE_HEADER_NAME = "Content-Type"
const AUTHORIZATION_HEADER_NAME = "Authorization"

const buildRequestUrl = (path: string): string => {
  const normalizedBase = webEnvironment.apiBaseUrl.replace(/\/$/, "")
  const normalizedPath = path.startsWith("/") ? path : `/${path}`
  return `${normalizedBase}${normalizedPath}`
}

export const getAdminAccessToken = (): string => {
  return sessionStorage.getItem(ADMIN_ACCESS_TOKEN_STORAGE_KEY) ?? ""
}

export const setAdminAccessToken = (accessToken: string): void => {
  sessionStorage.setItem(ADMIN_ACCESS_TOKEN_STORAGE_KEY, accessToken)
}

export const clearAdminAccessToken = (): void => {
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
  const adminAccessToken = getAdminAccessToken()
  const requestHeaders: Record<string, string> = {
    [CONTENT_TYPE_HEADER_NAME]: "application/json",
    ...(options.headers as Record<string, string> | undefined)
  }
  if (includeAccessToken && adminAccessToken.length > 0) {
    requestHeaders[AUTHORIZATION_HEADER_NAME] = `Bearer ${adminAccessToken}`
  }

  const response = await fetch(buildRequestUrl(path), {
    ...options,
    headers: requestHeaders
  })

  if (!response.ok) {
    const errorBody = await response.text()
    if (response.status === 401 && includeAccessToken && getAdminAccessToken() === adminAccessToken) {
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

export const adminApiClient = {
  get: <TResponse>(path: string, signal?: AbortSignal): Promise<TResponse> => request<TResponse>(path, { signal }),
  postPublic: <TResponse>(path: string, body: unknown): Promise<TResponse> =>
    request<TResponse>(path, { method: "POST", body: JSON.stringify(body) }, false),
  post: <TResponse>(path: string, body: unknown, signal?: AbortSignal): Promise<TResponse> =>
    request<TResponse>(path, { method: "POST", body: JSON.stringify(body), signal }),
  put: <TResponse>(path: string, body: unknown): Promise<TResponse> =>
    request<TResponse>(path, { method: "PUT", body: JSON.stringify(body) }),
  delete: <TResponse>(path: string): Promise<TResponse> =>
    request<TResponse>(path, { method: "DELETE" })
}
