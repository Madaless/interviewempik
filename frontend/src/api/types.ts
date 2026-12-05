// DTOs mirrored from the backend API (see Swagger UI at /api/docs).

export type AttributeType = 'TEXT' | 'NUMBER' | 'BOOLEAN' | 'DICTIONARY'
export type ProductStatus = 'DRAFT' | 'ACTIVE'

export interface Category {
  id: number
  parentId?: number
  name: string
  /** Full path, e.g. "Książki > Literatura > Kryminał". */
  path: string
}

export interface AttributeDefinition {
  id: number
  code: string
  name: string
  type: AttributeType
  multiValued: boolean
}

/** An attribute as it applies to a category, inherited ones included. */
export interface EffectiveAttribute extends AttributeDefinition {
  required: boolean
  definedInCategoryId: number
  definedInCategoryName: string
}

export interface DictionaryValue {
  id: number
  value: string
}

export interface CreatedDictionaryValue extends DictionaryValue {
  /** False when an equal value already existed and was returned instead. */
  created: boolean
}

export interface CompletenessSummary {
  filled: number
  required: number
}

export interface ProductListItem {
  id: number
  name: string
  ean: string
  categoryId: number
  categoryPath: string
  status: ProductStatus
  completeness: CompletenessSummary
  version: number
  updatedAt: string
}

export interface ProductPage {
  items: ProductListItem[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

/** Dictionary values come with their label; everything else is a JSON primitive. */
export type ProductAttributeValue = string | number | boolean | DictionaryValue

export interface Product {
  id: number
  ean: string
  name: string
  categoryId: number
  categoryPath: string
  status: ProductStatus
  version: number
  createdAt: string
  updatedAt: string
  completeness: CompletenessSummary & { missingAttributeIds: number[] }
  attributes: { attributeId: number; values: ProductAttributeValue[] }[]
}

export interface ProductRequest {
  ean: string
  name: string
  categoryId: number | null
  status: ProductStatus
  attributes: { attributeId: number; values: (string | number | boolean)[] }[]
  version?: number
}

export interface FieldError {
  field: string
  message: string
}
