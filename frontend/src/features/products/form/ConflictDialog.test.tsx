import { MantineProvider } from '@mantine/core'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'

import type { Product } from '../../../api/types'
import { ConflictDialog } from './ConflictDialog'

const current = { id: 1, updatedAt: '2026-12-05T13:13:00Z', version: 2 } as Product

function renderDialog(overrides: Partial<React.ComponentProps<typeof ConflictDialog>> = {}) {
  const props = {
    current,
    theirChanges: [{ field: 'Nazwa', before: 'Stara', after: 'Ich nazwa' }],
    myChanges: [{ field: 'Kolor', before: 'czerwony', after: 'niebieski' }],
    overlapping: [],
    onLoadTheirs: vi.fn(),
    onMerge: vi.fn(),
    onClose: vi.fn(),
    ...overrides,
  }
  render(
    <MantineProvider>
      <ConflictDialog {...props} />
    </MantineProvider>,
  )
  return props
}

describe('ConflictDialog', () => {
  it('shows both sets of changes', () => {
    renderDialog()
    expect(screen.getByText('Ich nazwa')).toBeInTheDocument()
    expect(screen.getByText('niebieski')).toBeInTheDocument()
    expect(screen.queryByText(/zmieniliście oboje/)).not.toBeInTheDocument()
  })

  it('warns about fields both people changed', () => {
    renderDialog({ overlapping: ['Nazwa'] })
    expect(screen.getByText(/zmieniliście oboje/)).toBeInTheDocument()
  })

  it('lets the user merge or take the saved version', async () => {
    const props = renderDialog()
    await userEvent.click(screen.getByRole('button', { name: /Połącz zmiany/ }))
    await userEvent.click(screen.getByRole('button', { name: 'Odrzuć moje zmiany' }))
    expect(props.onMerge).toHaveBeenCalledOnce()
    expect(props.onLoadTheirs).toHaveBeenCalledOnce()
  })

  it('renders nothing without a conflict', () => {
    renderDialog({ current: null })
    expect(screen.queryByText('Ich nazwa')).not.toBeInTheDocument()
  })
})
