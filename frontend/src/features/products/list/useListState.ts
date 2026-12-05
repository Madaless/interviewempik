import { useCallback, useEffect, useMemo } from 'react'
import { useSearchParams } from 'react-router'

import { type ListState, parseListState, serializeListState, updateListState } from './listState'

const LAST_LIST_SEARCH_KEY = 'catalog:lastListSearch'

/**
 * List state backed by the URL query string.
 *
 * @returns the parsed state and `update(patch, {replace})`; use `replace` for keystroke-level changes
 *          (search typing) so the back button does not walk through every letter.
 */
export function useListState() {
  const [searchParams, setSearchParams] = useSearchParams()
  const state = useMemo(() => parseListState(searchParams), [searchParams])

  const update = useCallback(
    (patch: Partial<ListState>, options?: { replace?: boolean }) => {
      setSearchParams((current) => serializeListState(updateListState(parseListState(current), patch)), {
        replace: options?.replace ?? false,
      })
    },
    [setSearchParams],
  )

  // Remembered so "back to list" from the product form returns to the same filtered view.
  useEffect(() => {
    sessionStorage.setItem(LAST_LIST_SEARCH_KEY, searchParams.toString())
  }, [searchParams])

  return { state, update }
}

export function lastListUrl(): string {
  const search = sessionStorage.getItem(LAST_LIST_SEARCH_KEY)
  return search ? `/?${search}` : '/'
}
