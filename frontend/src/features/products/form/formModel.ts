import type {
  AttributeDefinition,
  EffectiveAttribute,
  Product,
  ProductRequest,
  ProductStatus,
} from '../../../api/types'
import type { AttributeInputValue } from '../../../components/AttributeValueInput'

/** Same as the shared attribute input works with. */
export type FormAttributeValue = AttributeInputValue

export interface ProductFormValues {
  ean: string
  name: string
  categoryId: number | null
  status: ProductStatus
  /**
   * Values keyed `a<attributeId>`. react-hook-form treats numeric path segments as array indexes, hence the prefix.
   * Values of attributes outside the current category are kept here on purpose: switching the category back
   * before saving restores them. Only the request sent to the server is limited to the current category.
   */
  attributes: Record<string, FormAttributeValue[]>
}

export const attributeKey = (attributeId: number) => `a${attributeId}`
export const attributeIdOf = (key: string) => Number(key.slice(1))

export function emptyFormValues(): ProductFormValues {
  return { ean: '', name: '', categoryId: null, status: 'DRAFT', attributes: {} }
}

export function toFormValues(product: Product): ProductFormValues {
  const attributes: Record<string, FormAttributeValue[]> = {}
  for (const { attributeId, values } of product.attributes) {
    attributes[attributeKey(attributeId)] = values.map((v) =>
      typeof v === 'number' ? formatNumber(v) : v,
    )
  }
  return {
    ean: product.ean,
    name: product.name,
    categoryId: product.categoryId,
    status: product.status,
    attributes,
  }
}

/** A value counts as filled unless it is empty text. */
export function filledValues(values: FormAttributeValue[] | undefined): FormAttributeValue[] {
  return (values ?? []).filter((v) => (typeof v === 'string' ? v.trim() !== '' : v !== null && v !== undefined))
}

/** Builds the request: only attributes of the current category, empty values removed, numbers parsed. */
export function toRequest(values: ProductFormValues, effective: EffectiveAttribute[], version?: number): ProductRequest {
  return {
    ean: values.ean.trim(),
    name: values.name.trim(),
    categoryId: values.categoryId,
    status: values.status,
    attributes: effective
      .map((attribute) => ({
        attributeId: attribute.id,
        values: filledValues(values.attributes[attributeKey(attribute.id)]).map((v) => toApiValue(attribute, v)),
      }))
      .filter((a) => a.values.length > 0),
    version,
  }
}

/** Converts an entered value to its API form: dictionary values by id, numbers parsed. */
export function toApiValue(attribute: AttributeDefinition, value: FormAttributeValue): string | number | boolean {
  if (typeof value === 'object') return value.id
  if (typeof value === 'boolean') return value
  if (attribute.type === 'NUMBER') {
    const parsed = parseNumber(value)
    // An unparsable number is sent as typed; the server rejects it with a field error.
    return parsed ?? value.trim()
  }
  return value.trim()
}

export interface Completeness {
  filled: number
  required: number
  missing: EffectiveAttribute[]
}

/** Same rule as ProductRules on the backend, computed live while the user edits. */
export function computeCompleteness(values: ProductFormValues, effective: EffectiveAttribute[]): Completeness {
  const required = effective.filter((a) => a.required)
  const missing = required.filter((a) => filledValues(values.attributes[attributeKey(a.id)]).length === 0)
  return { filled: required.length - missing.length, required: required.length, missing }
}

export interface DroppedAttribute {
  attributeId: number
  name: string
  values: string[]
}

/** Values that will be lost on save because the (new) category does not define their attributes. */
export function droppedAttributes(
  values: ProductFormValues,
  effective: EffectiveAttribute[],
  definitions: AttributeDefinition[],
): DroppedAttribute[] {
  const applicable = new Set(effective.map((a) => attributeKey(a.id)))
  const names = new Map(definitions.map((d) => [attributeKey(d.id), d.name]))
  return Object.entries(values.attributes)
    .filter(([key, attributeValues]) => !applicable.has(key) && filledValues(attributeValues).length > 0)
    .map(([key, attributeValues]) => ({
      attributeId: attributeIdOf(key),
      name: names.get(key) ?? `Atrybut ${attributeIdOf(key)}`,
      values: filledValues(attributeValues).map(displayValue),
    }))
}

/** Client-side checks for instant feedback. The server validates everything again and has the final word. */
export function validateForm(values: ProductFormValues, effective: EffectiveAttribute[]): Record<string, string> {
  const errors: Record<string, string> = {}
  const ean = values.ean.trim()
  if (!ean) errors.ean = 'EAN jest wymagany.'
  else if (!isValidEan(ean)) errors.ean = 'EAN musi mieć 8 lub 13 cyfr i poprawną cyfrę kontrolną.'
  if (!values.name.trim()) errors.name = 'Nazwa jest wymagana.'
  if (values.categoryId === null) errors.categoryId = 'Kategoria jest wymagana.'

  for (const attribute of effective) {
    const filled = filledValues(values.attributes[attributeKey(attribute.id)])
    const field = `attributes.${attributeKey(attribute.id)}`
    if (attribute.type === 'NUMBER' && filled.some((v) => typeof v === 'string' && parseNumber(v) === null)) {
      errors[field] = 'Wartość musi być liczbą.'
    } else if (values.status === 'ACTIVE' && attribute.required && filled.length === 0) {
      errors[field] = 'Pole wymagane dla produktu aktywnego.'
    }
  }
  return errors
}

/** Maps a server field name (`attributes.12`) to the form field name (`attributes.a12`). */
export function toFormField(serverField: string): string {
  const match = /^attributes\.(\d+)$/.exec(serverField)
  return match ? `attributes.${attributeKey(Number(match[1]))}` : serverField
}

export function isValidEan(ean: string): boolean {
  if (!/^(\d{8}|\d{13})$/.test(ean)) return false
  const digits = [...ean].map(Number)
  const check = digits.pop()!
  const sum = digits.reverse().reduce((acc, digit, i) => acc + digit * (i % 2 === 0 ? 3 : 1), 0)
  return (10 - (sum % 10)) % 10 === check
}

export function parseNumber(text: string): number | null {
  const normalized = text.trim().replace(/\s/g, '').replace(',', '.')
  if (!/^-?\d+(\.\d+)?$/.test(normalized)) return null
  return Number(normalized)
}

function formatNumber(value: number): string {
  return String(value).replace('.', ',')
}

export function displayValue(value: FormAttributeValue): string {
  if (typeof value === 'boolean') return value ? 'Tak' : 'Nie'
  if (typeof value === 'object') return value.value
  return value.trim()
}

export interface FieldChange {
  field: string
  before: string
  after: string
}

/** Field-level differences between two versions, for the edit-conflict dialog. */
export function diffValues(
  before: ProductFormValues,
  after: ProductFormValues,
  labels: { categoryPath: (id: number | null) => string; attributeName: (id: number) => string },
): FieldChange[] {
  const changes: FieldChange[] = []
  const push = (field: string, a: string, b: string) => {
    if (a !== b) changes.push({ field, before: a || '—', after: b || '—' })
  }
  push('Nazwa', before.name.trim(), after.name.trim())
  push('EAN', before.ean.trim(), after.ean.trim())
  push('Kategoria', labels.categoryPath(before.categoryId), labels.categoryPath(after.categoryId))
  push('Status', statusLabel(before.status), statusLabel(after.status))

  const keys = new Set([...Object.keys(before.attributes), ...Object.keys(after.attributes)])
  for (const key of [...keys].sort()) {
    push(
      labels.attributeName(attributeIdOf(key)),
      filledValues(before.attributes[key]).map(displayValue).join(', '),
      filledValues(after.attributes[key]).map(displayValue).join(', '),
    )
  }
  return changes
}

const statusLabel = (status: ProductStatus) => (status === 'ACTIVE' ? 'Aktywny' : 'Szkic')

export interface MergeResult {
  merged: ProductFormValues
  /** Fields both sides changed (to different values); "mine" wins there, the user should review them. */
  overlapping: string[]
}

/**
 * Three-way merge for an edit conflict: starting from the other person's saved version ("theirs"), re-apply
 * only the fields this user actually changed relative to the version they started from ("base").
 * Fields only they changed are kept, so accepting the merge never silently reverts someone else's work.
 */
export function mergeValues(
  base: ProductFormValues,
  mine: ProductFormValues,
  theirs: ProductFormValues,
  attributeName: (id: number) => string,
): MergeResult {
  const merged: ProductFormValues = { ...theirs, attributes: { ...theirs.attributes } }
  const overlapping: string[] = []

  const scalar = <K extends 'name' | 'ean' | 'categoryId' | 'status'>(key: K, label: string) => {
    const norm = (v: ProductFormValues[K]) => (typeof v === 'string' ? v.trim() : v)
    if (norm(mine[key]) === norm(base[key])) return
    if (norm(theirs[key]) !== norm(base[key]) && norm(theirs[key]) !== norm(mine[key])) overlapping.push(label)
    merged[key] = mine[key]
  }
  scalar('name', 'Nazwa')
  scalar('ean', 'EAN')
  scalar('categoryId', 'Kategoria')
  scalar('status', 'Status')

  const keys = new Set([...Object.keys(base.attributes), ...Object.keys(mine.attributes)])
  for (const key of keys) {
    const b = comparable(base.attributes[key])
    const m = comparable(mine.attributes[key])
    if (m === b) continue
    const t = comparable(theirs.attributes[key])
    if (t !== b && t !== m) overlapping.push(attributeName(attributeIdOf(key)))
    merged.attributes[key] = mine.attributes[key] ?? []
  }
  return { merged, overlapping }
}

function comparable(values: FormAttributeValue[] | undefined): string {
  return JSON.stringify(filledValues(values).map((v) => (typeof v === 'object' ? v.id : typeof v === 'string' ? v.trim() : v)))
}
