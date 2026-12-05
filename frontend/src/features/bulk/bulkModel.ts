import type { AttributeDefinition, BulkChangeRequest, BulkOperation, ProductFilterRequest } from '../../api/types'
import type { AttributeInputValue } from '../../components/AttributeValueInput'
import { filledValues, parseNumber, toApiValue } from '../products/form/formModel'
import { type ListState, toApiParams } from '../products/list/listState'

/**
 * Products a bulk change applies to: rows ticked by hand, or every product matching the current filters
 * (possibly tens of thousands, never loaded into the browser; the server resolves the filter itself).
 */
export type BulkSelection = { kind: 'ids'; ids: ReadonlySet<number> } | { kind: 'filter'; total: number }

export const EMPTY_SELECTION: BulkSelection = { kind: 'ids', ids: new Set() }

export function selectionSize(selection: BulkSelection): number {
  return selection.kind === 'ids' ? selection.ids.size : selection.total
}

/**
 * @param visibleIds rows of the current page; unticking a row while "all matching" is on falls back to an
 *                   explicit selection of the visible rows (minus that one), as there is nothing else to show
 */
export function toggleIds(selection: BulkSelection, ids: number[], selected: boolean, visibleIds: number[]): BulkSelection {
  const next = new Set(selection.kind === 'ids' ? selection.ids : visibleIds)
  ids.forEach((id) => (selected ? next.add(id) : next.delete(id)))
  return { kind: 'ids', ids: next }
}

/** The filters of the list as the bulk API expects them: the same fields, so "matching" means the same thing. */
export function toFilterRequest(state: ListState): ProductFilterRequest {
  const { q, categoryId, status, attributeId, dictionaryValueId } = toApiParams(state)
  return { q, categoryId, status: status as ProductFilterRequest['status'], attributeId, dictionaryValueId }
}

/** Identity of the filters (not sort or page): when it changes, the selection no longer means the same. */
export function filterKey(state: ListState): string {
  return JSON.stringify(toFilterRequest(state))
}

export interface BulkDraft {
  attribute: AttributeDefinition | null
  operation: BulkOperation
  values: AttributeInputValue[]
}

/** @returns an error message for the value field, or null when the draft can be submitted */
export function validateDraft(draft: BulkDraft): string | null {
  if (!draft.attribute || draft.operation === 'CLEAR') return null
  const filled = filledValues(draft.values)
  if (filled.length === 0) return 'Podaj wartość do ustawienia.'
  if (draft.attribute.type === 'NUMBER' && filled.some((v) => typeof v === 'string' && parseNumber(v) === null)) {
    return 'Wartość musi być liczbą.'
  }
  return null
}

export function toBulkRequest(draft: BulkDraft, selection: BulkSelection, state: ListState): BulkChangeRequest {
  const attribute = draft.attribute!
  return {
    attributeId: attribute.id,
    operation: draft.operation,
    values: draft.operation === 'SET' ? filledValues(draft.values).map((v) => toApiValue(attribute, v)) : [],
    ...(selection.kind === 'ids' ? { productIds: [...selection.ids] } : { filter: toFilterRequest(state) }),
  }
}
