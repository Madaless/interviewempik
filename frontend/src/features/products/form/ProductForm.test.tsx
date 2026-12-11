import { MantineProvider } from '@mantine/core'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import type { AttributeDefinition, Category, EffectiveAttribute, Product } from '../../../api/types'
import { ProductForm } from './ProductForm'

const categories: Category[] = [
  { id: 1, name: 'Książki', path: 'Książki' },
  { id: 2, parentId: 1, name: 'Kryminał', path: 'Książki > Kryminał' },
]

const author: AttributeDefinition = { id: 10, code: 'author', name: 'Autor', type: 'TEXT', multiValued: false }
const pages: AttributeDefinition = { id: 11, code: 'pages', name: 'Liczba stron', type: 'NUMBER', multiValued: false }
const color: AttributeDefinition = { id: 12, code: 'color', name: 'Kolor okładki', type: 'TEXT', multiValued: false }

/** Kryminał: author required (inherited from Książki), pages optional. No colour. */
const crimeAttributes: EffectiveAttribute[] = [
  { ...author, required: true, definedInCategoryId: 1, definedInCategoryName: 'Książki' },
  { ...pages, required: false, definedInCategoryId: 2, definedInCategoryName: 'Kryminał' },
]

const product: Product = {
  id: 7,
  ean: '5900000000008',
  name: 'Zbrodnia i kara',
  categoryId: 2,
  categoryPath: 'Książki > Kryminał',
  status: 'ACTIVE',
  version: 3,
  createdAt: '2026-12-01T10:00:00Z',
  updatedAt: '2026-12-01T10:00:00Z',
  completeness: { filled: 1, required: 1, missingAttributeIds: [] },
  attributes: [
    { attributeId: 10, values: ['Fiodor Dostojewski'] },
    { attributeId: 11, values: [500] },
  ],
}

type Handler = (body: unknown) => { status: number; body: unknown }
let putHandler: Handler
let fetchMock: ReturnType<typeof vi.fn>

/** A tiny fake of the catalog API: metadata for the form, and a configurable PUT. */
function installApi() {
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    const respond = (status: number, body: unknown) => new Response(JSON.stringify(body), { status })
    if (method === 'GET' && url === '/api/categories') return respond(200, categories)
    if (method === 'GET' && url === '/api/attributes') return respond(200, [author, pages, color])
    if (method === 'GET' && url === '/api/categories/2/attributes') return respond(200, crimeAttributes)
    if (method === 'PUT' && url === '/api/products/7') {
      const result = putHandler(JSON.parse(String(init?.body)))
      return respond(result.status, result.body)
    }
    return respond(404, { code: 'NOT_FOUND', detail: `Unexpected ${method} ${url}` })
  })
  vi.stubGlobal('fetch', fetchMock)
}

function renderForm(initial: Product = product) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  // A data router: the unsaved-changes guard relies on useBlocker.
  const router = createMemoryRouter([{ path: '/products/:id', element: <ProductForm product={initial} /> }], {
    initialEntries: [`/products/${initial.id}`],
  })
  render(
    <MantineProvider>
      <QueryClientProvider client={queryClient}>
        <RouterProvider router={router} />
      </QueryClientProvider>
    </MantineProvider>,
  )
}

const putCalls = () => fetchMock.mock.calls.filter(([, init]) => init?.method === 'PUT')

beforeEach(() => {
  installApi()
  putHandler = (body) => ({ status: 200, body: { ...product, ...(body as object), version: 4 } })
  Element.prototype.scrollIntoView = vi.fn()
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('ProductForm', () => {
  it('builds fields from the category, inherited ones included', async () => {
    renderForm()

    expect(await screen.findByLabelText(/^Autor/)).toHaveValue('Fiodor Dostojewski')
    expect(screen.getByText('Dziedziczony z kategorii „Książki”')).toBeInTheDocument()
    expect(screen.getByLabelText(/^Liczba stron/)).toHaveValue('500')
  })

  it('does not save an active product with an empty required attribute', async () => {
    renderForm()
    const user = userEvent.setup()

    await user.clear(await screen.findByLabelText(/^Autor/))

    expect(screen.getByText('0/1')).toBeInTheDocument()
    expect(screen.getByText(/Produkt aktywny nie może mieć pustych wymaganych atrybutów/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Zapisz zmiany' }))

    expect(await screen.findByText('Pole wymagane dla produktu aktywnego.')).toBeInTheDocument()
    expect(putCalls()).toHaveLength(0)
  })

  it('warns about values the category does not define and leaves them out of the save', async () => {
    // E.g. right after a category change: the colour belongs to the previous category.
    renderForm({ ...product, attributes: [...product.attributes, { attributeId: 12, values: ['czerwony'] }] })
    const user = userEvent.setup()

    expect(await screen.findByText('Te wartości zostaną usunięte przy zapisie')).toBeInTheDocument()
    expect(screen.getByText('czerwony', { exact: false })).toBeInTheDocument()

    const name = screen.getByLabelText(/^Nazwa/)
    await user.clear(name)
    await user.type(name, 'Zbrodnia i kara (wyd. II)')
    await user.click(screen.getByRole('button', { name: 'Zapisz zmiany' }))
    // Nothing is lost without an explicit confirmation.
    expect(putCalls()).toHaveLength(0)
    await user.click(await screen.findByRole('button', { name: 'Usuń i zapisz' }))

    await waitFor(() => expect(putCalls()).toHaveLength(1))
    const body = JSON.parse(String(putCalls()[0][1].body))
    expect(body).toMatchObject({ name: 'Zbrodnia i kara (wyd. II)', version: 3 })
    expect(body.attributes).toEqual([
      { attributeId: 10, values: ['Fiodor Dostojewski'] },
      { attributeId: 11, values: [500] },
    ])
  })

  it('shows both sets of changes when someone else saved first', async () => {
    putHandler = () => ({
      status: 409,
      body: {
        code: 'VERSION_CONFLICT',
        detail: 'Produkt został zmieniony.',
        current: { ...product, name: 'Nazwa od Anny', version: 4, updatedAt: '2026-12-02T09:00:00Z' },
      },
    })
    renderForm()
    const user = userEvent.setup()

    const pagesField = await screen.findByLabelText(/^Liczba stron/)
    await user.clear(pagesField)
    await user.type(pagesField, '520')
    await user.click(screen.getByRole('button', { name: 'Zapisz zmiany' }))

    expect(await screen.findByText('Ktoś zmienił ten produkt w międzyczasie')).toBeInTheDocument()
    expect(screen.getByText('Nazwa od Anny')).toBeInTheDocument()
    expect(screen.getByText('520')).toBeInTheDocument()
  })
})
