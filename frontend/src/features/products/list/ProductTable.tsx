import { Anchor, Checkbox, Table, Text, Tooltip, UnstyledButton } from '@mantine/core'
import { IconArrowDown, IconArrowUp, IconArrowsSort } from '@tabler/icons-react'
import { Link } from 'react-router'

import type { ProductListItem } from '../../../api/types'
import { CompletenessBadge, StatusBadge } from '../../../components/badges'
import { formatDateTime } from '../../../lib/format'
import type { SortKey } from './listState'

interface Props {
  items: ProductListItem[]
  sort: SortKey
  onSort: (sort: SortKey) => void
  isSelected: (id: number) => boolean
  onSelect: (ids: number[], selected: boolean) => void
}

export function ProductTable({ items, sort, onSort, isSelected, onSelect }: Props) {
  const ids = items.map((p) => p.id)
  const selectedCount = ids.filter(isSelected).length

  return (
    <Table.ScrollContainer minWidth={900}>
      <Table striped highlightOnHover verticalSpacing="xs">
        <Table.Thead>
          <Table.Tr>
            <Table.Th w={40}>
              <Checkbox
                aria-label="Zaznacz wszystkie na tej stronie"
                checked={selectedCount === ids.length}
                indeterminate={selectedCount > 0 && selectedCount < ids.length}
                onChange={(e) => onSelect(ids, e.currentTarget.checked)}
              />
            </Table.Th>
            <Table.Th>
              <SortHeader label="Nazwa" field="name" sort={sort} onSort={onSort} />
            </Table.Th>
            <Table.Th>EAN</Table.Th>
            <Table.Th>Kategoria</Table.Th>
            <Table.Th>Status</Table.Th>
            <Table.Th>Kompletność</Table.Th>
            <Table.Th>
              <SortHeader label="Modyfikacja" field="updatedAt" sort={sort} onSort={onSort} />
            </Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {items.map((product) => (
            <Table.Tr key={product.id} bg={isSelected(product.id) ? 'var(--mantine-color-blue-light)' : undefined}>
              <Table.Td>
                <Checkbox
                  aria-label={`Zaznacz ${product.name}`}
                  checked={isSelected(product.id)}
                  onChange={(e) => onSelect([product.id], e.currentTarget.checked)}
                />
              </Table.Td>
              <Table.Td>
                <Anchor component={Link} to={`/products/${product.id}`} fw={500}>
                  {product.name}
                </Anchor>
              </Table.Td>
              <Table.Td>
                <Text size="sm" ff="monospace">
                  {product.ean}
                </Text>
              </Table.Td>
              <Table.Td maw={320}>
                <Tooltip label={product.categoryPath} openDelay={400}>
                  <Text size="sm" truncate="start">
                    {product.categoryPath}
                  </Text>
                </Tooltip>
              </Table.Td>
              <Table.Td>
                <StatusBadge status={product.status} />
              </Table.Td>
              <Table.Td>
                <CompletenessBadge completeness={product.completeness} />
              </Table.Td>
              <Table.Td>
                <Text size="sm" style={{ whiteSpace: 'nowrap' }}>
                  {formatDateTime(product.updatedAt)}
                </Text>
              </Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  )
}

function SortHeader({ label, field, sort, onSort }: {
  label: string
  field: 'name' | 'updatedAt'
  sort: SortKey
  onSort: (sort: SortKey) => void
}) {
  const [currentField, direction] = sort.split(',') as ['name' | 'updatedAt', 'asc' | 'desc']
  const active = currentField === field
  // First click: names A→Z, dates newest first; next click flips.
  const firstDirection = field === 'name' ? 'asc' : 'desc'
  const next = `${field},${active ? (direction === 'asc' ? 'desc' : 'asc') : firstDirection}` as SortKey
  const Icon = !active ? IconArrowsSort : direction === 'asc' ? IconArrowUp : IconArrowDown

  return (
    <UnstyledButton
      onClick={() => onSort(next)}
      aria-sort={active ? (direction === 'asc' ? 'ascending' : 'descending') : undefined}
      style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontWeight: 700 }}
    >
      {label}
      <Icon size={14} opacity={active ? 1 : 0.4} />
    </UnstyledButton>
  )
}
