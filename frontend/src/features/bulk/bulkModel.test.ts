import { describe, expect, it } from 'vitest'

import type { AttributeDefinition } from '../../api/types'
import { DEFAULT_LIST_STATE } from '../products/list/listState'
import {
  type BulkSelection,
  EMPTY_SELECTION,
  filterKey,
  selectionSize,
  toBulkRequest,
  toggleIds,
  validateDraft,
} from './bulkModel'

const publisher: AttributeDefinition = { id: 5, code: 'publisher', name: 'Wydawnictwo', type: 'DICTIONARY', multiValued: false }
const pages: AttributeDefinition = { id: 7, code: 'pages', name: 'Liczba stron', type: 'NUMBER', multiValued: false }

describe('toggleIds', () => {
  it('adds and removes ticked rows', () => {
    const selected = toggleIds(EMPTY_SELECTION, [1, 2, 3], true, [1, 2, 3])
    expect(selectionSize(selected)).toBe(3)
    expect(selectionSize(toggleIds(selected, [2], false, [1, 2, 3]))).toBe(2)
  })

  it('falls back to the visible rows when a row is unticked in "all matching" mode', () => {
    const all: BulkSelection = { kind: 'filter', total: 27_059 }
    const next = toggleIds(all, [2], false, [1, 2, 3])
    expect(next).toEqual({ kind: 'ids', ids: new Set([1, 3]) })
  })
})

describe('filterKey', () => {
  it('ignores sort and page, which do not change which products match', () => {
    const base = { ...DEFAULT_LIST_STATE, q: 'zegarek' }
    expect(filterKey({ ...base, sort: 'name,asc', page: 4 })).toBe(filterKey(base))
    expect(filterKey({ ...base, status: 'ACTIVE' })).not.toBe(filterKey(base))
  })
})

describe('validateDraft', () => {
  it('requires a value to set, but not to clear', () => {
    expect(validateDraft({ attribute: publisher, operation: 'SET', values: [] })).toBe('Podaj wartość do ustawienia.')
    expect(validateDraft({ attribute: publisher, operation: 'CLEAR', values: [] })).toBeNull()
  })

  it('checks numbers the same way as the product form', () => {
    expect(validateDraft({ attribute: pages, operation: 'SET', values: ['12,'] })).toBe('Wartość musi być liczbą.')
    expect(validateDraft({ attribute: pages, operation: 'SET', values: ['12,5'] })).toBeNull()
  })
})

describe('toBulkRequest', () => {
  it('sends ticked ids', () => {
    const request = toBulkRequest(
      { attribute: publisher, operation: 'SET', values: [{ id: 20001, value: 'Znak' }] },
      { kind: 'ids', ids: new Set([3, 1]) },
      DEFAULT_LIST_STATE,
    )
    expect(request).toEqual({ attributeId: 5, operation: 'SET', values: [20001], productIds: [3, 1] })
  })

  it('sends the list filters, not ids, for "all matching"', () => {
    const state = { ...DEFAULT_LIST_STATE, q: 'zegarek', categoryId: 2, status: 'DRAFT' as const, page: 3 }
    const request = toBulkRequest({ attribute: pages, operation: 'SET', values: ['1 200'] }, { kind: 'filter', total: 900 }, state)
    expect(request).toEqual({
      attributeId: 7,
      operation: 'SET',
      values: [1200],
      filter: { q: 'zegarek', categoryId: 2, status: 'DRAFT', attributeId: undefined, dictionaryValueId: undefined },
    })
  })

  it('sends no values when clearing', () => {
    const request = toBulkRequest({ attribute: pages, operation: 'CLEAR', values: ['5'] }, { kind: 'ids', ids: new Set([1]) }, DEFAULT_LIST_STATE)
    expect(request.values).toEqual([])
  })
})
