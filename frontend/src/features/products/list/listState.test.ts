import { describe, expect, it } from 'vitest'

import {
  DEFAULT_LIST_STATE,
  hasActiveFilters,
  parseListState,
  serializeListState,
  toApiParams,
  updateListState,
  type ListState,
} from './listState'

const parse = (query: string) => parseListState(new URLSearchParams(query))

describe('parseListState', () => {
  it('gives defaults for an empty URL', () => {
    expect(parse('')).toEqual(DEFAULT_LIST_STATE)
  })

  it('reads every parameter', () => {
    expect(parse('q=zegarek&categoryId=12&status=ACTIVE&attributeId=5&dictionaryValueId=20001&sort=name,asc&page=3')).toEqual({
      q: 'zegarek',
      categoryId: 12,
      status: 'ACTIVE',
      attributeId: 5,
      dictionaryValueId: 20001,
      sort: 'name,asc',
      page: 3,
    })
  })

  it('falls back to defaults for hand-edited garbage instead of breaking the page', () => {
    expect(parse('categoryId=abc&status=DELETED&sort=price,asc&page=-2&attributeId=0')).toEqual(DEFAULT_LIST_STATE)
    expect(parse('page=1.5').page).toBe(1)
    expect(parse('categoryId=99999999999999999999').categoryId).toBeNull()
  })

  it('drops a dictionary value that comes without its attribute', () => {
    expect(parse('dictionaryValueId=20001').dictionaryValueId).toBeNull()
  })
})

describe('serializeListState', () => {
  it('writes nothing for the default state, so the plain list has a clean URL', () => {
    expect(serializeListState(DEFAULT_LIST_STATE).toString()).toBe('')
  })

  it('round-trips through the URL', () => {
    const state: ListState = {
      q: 'książka',
      categoryId: 7,
      status: 'DRAFT',
      attributeId: 5,
      dictionaryValueId: 20001,
      sort: 'updatedAt,asc',
      page: 4,
    }
    expect(parseListState(serializeListState(state))).toEqual(state)
  })
})

describe('updateListState', () => {
  const onPage5: ListState = { ...DEFAULT_LIST_STATE, page: 5 }

  it('keeps the page when only the page changes', () => {
    expect(updateListState(onPage5, { page: 6 }).page).toBe(6)
  })

  it('goes back to page 1 when a filter or the sort changes', () => {
    expect(updateListState(onPage5, { status: 'ACTIVE' }).page).toBe(1)
    expect(updateListState(onPage5, { sort: 'name,asc' }).page).toBe(1)
    expect(updateListState(onPage5, { q: 'abc' }).page).toBe(1)
  })

  it('clears the dictionary value when the attribute changes', () => {
    const state = { ...DEFAULT_LIST_STATE, attributeId: 5, dictionaryValueId: 20001 }
    expect(updateListState(state, { attributeId: 6 }).dictionaryValueId).toBeNull()
    expect(updateListState(state, { attributeId: 5 }).dictionaryValueId).toBe(20001)
  })
})

describe('toApiParams', () => {
  it('converts the one-based page to the zero-based API page', () => {
    expect(toApiParams({ ...DEFAULT_LIST_STATE, page: 3 }).page).toBe(2)
  })

  it('does not send an attribute without a chosen value', () => {
    const params = toApiParams({ ...DEFAULT_LIST_STATE, attributeId: 5 })
    expect(params.attributeId).toBeUndefined()
    expect(params.dictionaryValueId).toBeUndefined()
  })
})

describe('hasActiveFilters', () => {
  it('ignores sort, page and an attribute without a value', () => {
    expect(hasActiveFilters({ ...DEFAULT_LIST_STATE, sort: 'name,asc', page: 2, attributeId: 5 })).toBe(false)
    expect(hasActiveFilters({ ...DEFAULT_LIST_STATE, q: 'x' })).toBe(true)
  })
})
