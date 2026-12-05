import type { FieldError } from './types'

/**
 * Error returned by the API as RFC 7807 problem details.
 * `code` is stable and meant for branching (VALIDATION_FAILED, VERSION_CONFLICT, NOT_FOUND, ...),
 * `detail` is a user-facing message.
 */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: FieldError[]
  /** Current state of the resource, sent with VERSION_CONFLICT. */
  readonly current: unknown

  constructor(status: number, body: Record<string, unknown> | null) {
    const detail = typeof body?.detail === 'string' ? body.detail : `Błąd serwera (${status}).`
    super(detail)
    this.name = 'ApiError'
    this.status = status
    this.code = typeof body?.code === 'string' ? body.code : 'UNKNOWN'
    this.fieldErrors = Array.isArray(body?.errors) ? (body.errors as FieldError[]) : []
    this.current = body?.current
  }

  get isConflict() {
    return this.code === 'VERSION_CONFLICT'
  }

  get isValidation() {
    return this.code === 'VALIDATION_FAILED'
  }
}

type Query = Record<string, string | number | boolean | null | undefined>

export function buildQuery(params: Query): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== null && value !== undefined && value !== '') {
      search.set(key, String(value))
    }
  }
  const query = search.toString()
  return query ? `?${query}` : ''
}

async function request<T>(method: string, path: string, body?: unknown, signal?: AbortSignal): Promise<T> {
  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      method,
      headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    })
  } catch (error) {
    if ((error as Error).name === 'AbortError') throw error
    throw new ApiError(0, { detail: 'Brak połączenia z serwerem. Sprawdź połączenie i spróbuj ponownie.' })
  }

  const text = await response.text()
  const json = text ? safeParse(text) : null
  if (!response.ok) {
    throw new ApiError(response.status, json as Record<string, unknown> | null)
  }
  return json as T
}

function safeParse(text: string): unknown {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

export const http = {
  get: <T>(path: string, signal?: AbortSignal) => request<T>('GET', path, undefined, signal),
  post: <T>(path: string, body: unknown) => request<T>('POST', path, body),
  put: <T>(path: string, body: unknown) => request<T>('PUT', path, body),
}
