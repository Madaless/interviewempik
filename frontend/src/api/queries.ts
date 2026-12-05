import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { buildQuery, http } from './client'
import type {
  AttributeDefinition,
  Category,
  CreatedDictionaryValue,
  DictionaryValue,
  EffectiveAttribute,
  Product,
  ProductPage,
  ProductRequest,
  BulkChangeRequest,
  BulkJob,
  SkippedPage,
} from './types'

/** Query keys in one place, so invalidation cannot drift from the keys used for fetching. */
export const keys = {
  categories: ['categories'] as const,
  categoryAttributes: (categoryId: number) => ['categories', categoryId, 'attributes'] as const,
  attributes: (type?: string) => ['attributes', type ?? 'all'] as const,
  products: ['products'] as const,
  productList: (params: object) => ['products', 'list', params] as const,
  product: (id: number) => ['products', id] as const,
  dictionary: (attributeId: number) => ['dictionary', attributeId] as const,
  dictionarySearch: (attributeId: number, query: string) => ['dictionary', attributeId, 'search', query] as const,
  dictionaryValue: (attributeId: number, valueId: number) => ['dictionary', attributeId, 'value', valueId] as const,
  bulkJob: (id: number) => ['bulk-changes', id] as const,
  bulkSkipped: (id: number, page: number) => ['bulk-changes', id, 'skipped', page] as const,
}

// Catalog metadata changes rarely: cache it for the whole session.
const METADATA = { staleTime: Infinity, gcTime: Infinity } as const

export function useCategories() {
  return useQuery({
    queryKey: keys.categories,
    queryFn: ({ signal }) => http.get<Category[]>('/categories', signal),
    ...METADATA,
  })
}

export function useCategoryAttributes(categoryId: number | null) {
  return useQuery({
    queryKey: keys.categoryAttributes(categoryId ?? 0),
    queryFn: ({ signal }) => http.get<EffectiveAttribute[]>(`/categories/${categoryId}/attributes`, signal),
    enabled: categoryId !== null,
    ...METADATA,
  })
}

export function useAttributes(type?: 'DICTIONARY') {
  return useQuery({
    queryKey: keys.attributes(type),
    queryFn: ({ signal }) => http.get<AttributeDefinition[]>(`/attributes${buildQuery({ type })}`, signal),
    ...METADATA,
  })
}

export interface ProductListParams {
  q?: string
  categoryId?: number
  status?: string
  attributeId?: number
  dictionaryValueId?: number
  sort?: string
  page: number // zero-based, as the API expects
  size: number
}

export function useProductList(params: ProductListParams) {
  return useQuery({
    queryKey: keys.productList(params),
    queryFn: ({ signal }) => http.get<ProductPage>(`/products${buildQuery({ ...params })}`, signal),
    // Keep showing the previous page while the next one loads: no flicker, no layout jump.
    placeholderData: keepPreviousData,
  })
}

export function useProduct(id: number | null) {
  return useQuery({
    queryKey: keys.product(id ?? 0),
    queryFn: ({ signal }) => http.get<Product>(`/products/${id}`, signal),
    enabled: id !== null,
    // The form owns the data while editing; refetching under the user's hands would reset it.
    staleTime: Infinity,
  })
}

export function useSaveProduct() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ id, request }: { id: number | null; request: ProductRequest }) =>
      id === null ? http.post<Product>('/products', request) : http.put<Product>(`/products/${id}`, request),
    onSuccess: (product) => {
      queryClient.setQueryData(keys.product(product.id), product)
      void queryClient.invalidateQueries({ queryKey: [...keys.products, 'list'] })
    },
  })
}

export function useDictionarySearch(attributeId: number, query: string, enabled: boolean) {
  return useQuery({
    queryKey: keys.dictionarySearch(attributeId, query),
    queryFn: ({ signal }) =>
      http.get<DictionaryValue[]>(`/attributes/${attributeId}/dictionary-values${buildQuery({ q: query })}`, signal),
    enabled,
    staleTime: 60_000,
    placeholderData: keepPreviousData,
  })
}

export function useDictionaryValue(attributeId: number | undefined, valueId: number | undefined) {
  return useQuery({
    queryKey: keys.dictionaryValue(attributeId ?? 0, valueId ?? 0),
    queryFn: ({ signal }) =>
      http.get<DictionaryValue>(`/attributes/${attributeId}/dictionary-values/${valueId}`, signal),
    enabled: attributeId !== undefined && valueId !== undefined,
    ...METADATA,
  })
}

export function useCreateDictionaryValue(attributeId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (value: string) =>
      http.post<CreatedDictionaryValue>(`/attributes/${attributeId}/dictionary-values`, { value }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.dictionary(attributeId) }),
  })
}

export function useSubmitBulkChange() {
  return useMutation({
    mutationFn: (request: BulkChangeRequest) => http.post<BulkJob>('/bulk-changes', request),
  })
}

const isFinished = (job: BulkJob | undefined) => job?.status === 'COMPLETED' || job?.status === 'FAILED'

/** Polls while the job runs; once it is finished, product lists are refetched to show the new values. */
export function useBulkJob(id: number) {
  const queryClient = useQueryClient()
  return useQuery({
    queryKey: keys.bulkJob(id),
    queryFn: async ({ signal }) => {
      const job = await http.get<BulkJob>(`/bulk-changes/${id}`, signal)
      if (isFinished(job)) {
        void queryClient.invalidateQueries({ queryKey: keys.products })
      }
      return job
    },
    refetchInterval: (query) => (isFinished(query.state.data) ? false : 1000),
    // A finished job never changes again.
    staleTime: (query) => (isFinished(query.state.data) ? Infinity : 0),
  })
}

export function useBulkSkipped(id: number, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.bulkSkipped(id, page),
    queryFn: ({ signal }) => http.get<SkippedPage>(`/bulk-changes/${id}/skipped${buildQuery({ page, size: 20 })}`, signal),
    enabled,
    placeholderData: keepPreviousData,
  })
}
