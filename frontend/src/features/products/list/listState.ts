import type { ProductListParams } from '../../../api/queries'
import type { ProductStatus } from '../../../api/types'

/**
 * State of the product list view. The URL is its single source of truth: it survives a refresh and can be
 * sent to a colleague as-is. Nothing is mirrored in component state or localStorage.
 */
export interface ListState {
  q: string
  categoryId: number | null
  status: ProductStatus | null
  /** Dictionary attribute used for filtering, e.g. publisher. */
  attributeId: number | null
  dictionaryValueId: number | null
  sort: SortKey
  /** One-based, as shown to the user and in the URL. */
  page: number
}

export const SORT_KEYS = ['updatedAt,desc', 'updatedAt,asc', 'name,asc', 'name,desc'] as const
export type SortKey = (typeof SORT_KEYS)[number]

export const PAGE_SIZE = 50

export const DEFAULT_LIST_STATE: ListState = {
  q: '',
  categoryId: null,
  status: null,
  attributeId: null,
  dictionaryValueId: null,
  sort: 'updatedAt,desc',
  page: 1,
}

/** Tolerant parsing: a hand-edited or outdated link falls back to defaults instead of breaking the page. */
export function parseListState(search: URLSearchParams): ListState {
  const status = search.get('status')
  const sort = search.get('sort')
  const attributeId = positiveInt(search.get('attributeId'))
  return {
    q: search.get('q')?.trim() ?? '',
    categoryId: positiveInt(search.get('categoryId')),
    status: status === 'DRAFT' || status === 'ACTIVE' ? status : null,
    attributeId,
    // A value without its attribute cannot be shown in the filter bar, so it is dropped.
    dictionaryValueId: attributeId === null ? null : positiveInt(search.get('dictionaryValueId')),
    sort: SORT_KEYS.includes(sort as SortKey) ? (sort as SortKey) : DEFAULT_LIST_STATE.sort,
    page: positiveInt(search.get('page')) ?? 1,
  }
}

/** Only non-default values go into the URL, so shared links stay short and readable. */
export function serializeListState(state: ListState): URLSearchParams {
  const search = new URLSearchParams()
  if (state.q) search.set('q', state.q)
  if (state.categoryId !== null) search.set('categoryId', String(state.categoryId))
  if (state.status !== null) search.set('status', state.status)
  if (state.attributeId !== null) search.set('attributeId', String(state.attributeId))
  if (state.attributeId !== null && state.dictionaryValueId !== null) {
    search.set('dictionaryValueId', String(state.dictionaryValueId))
  }
  if (state.sort !== DEFAULT_LIST_STATE.sort) search.set('sort', state.sort)
  if (state.page !== 1) search.set('page', String(state.page))
  return search
}

/**
 * Applies a change. Any change other than the page itself starts from page 1, otherwise a narrower filter
 * could leave the user on a page that no longer exists.
 */
export function updateListState(state: ListState, patch: Partial<ListState>): ListState {
  const next = { ...state, ...patch }
  if (patch.attributeId !== undefined && patch.attributeId !== state.attributeId && patch.dictionaryValueId === undefined) {
    next.dictionaryValueId = null
  }
  const onlyPageChanged = Object.keys(patch).every((key) => key === 'page')
  if (!onlyPageChanged) {
    next.page = 1
  }
  return next
}

export function toApiParams(state: ListState): ProductListParams {
  return {
    q: state.q || undefined,
    categoryId: state.categoryId ?? undefined,
    status: state.status ?? undefined,
    attributeId: state.dictionaryValueId !== null ? (state.attributeId ?? undefined) : undefined,
    dictionaryValueId: state.dictionaryValueId ?? undefined,
    sort: state.sort,
    page: state.page - 1,
    size: PAGE_SIZE,
  }
}

export function hasActiveFilters(state: ListState): boolean {
  return Boolean(state.q || state.categoryId !== null || state.status !== null || state.dictionaryValueId !== null)
}

function positiveInt(value: string | null): number | null {
  if (value === null || !/^\d+$/.test(value)) return null
  const number = Number(value)
  return number > 0 && Number.isSafeInteger(number) ? number : null
}
