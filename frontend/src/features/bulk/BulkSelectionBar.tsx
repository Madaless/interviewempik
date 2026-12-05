import { Anchor, Button, Group, Paper, Text } from '@mantine/core'
import { IconEdit } from '@tabler/icons-react'

import { formatInteger, pluralize } from '../../lib/format'
import { type BulkSelection, selectionSize } from './bulkModel'

interface Props {
  selection: BulkSelection
  /** Products matching the current filters. */
  total: number
  /** All rows of the current page are ticked. */
  pageFullySelected: boolean
  onSelectAllMatching: () => void
  onClear: () => void
  onEdit: () => void
}

const products = (n: number) => `${formatInteger(n)} ${pluralize(n, 'produkt', 'produkty', 'produktów')}`

/** Shown above the table while something is selected; offers to extend the selection to every matching product. */
export function BulkSelectionBar({ selection, total, pageFullySelected, onSelectAllMatching, onClear, onEdit }: Props) {
  const size = selectionSize(selection)
  const canExtend = selection.kind === 'ids' && pageFullySelected && total > size

  return (
    <Paper withBorder p="xs" px="md" bg="var(--mantine-color-blue-light)">
      <Group justify="space-between" gap="sm">
        <Group gap="md">
          <Text size="sm" fw={500}>
            {selection.kind === 'filter'
              ? `Wybrano wszystkie ${products(size)} pasujące do filtrów`
              : `Zaznaczono ${products(size)}`}
          </Text>
          {canExtend && (
            <Anchor component="button" size="sm" onClick={onSelectAllMatching}>
              Zaznacz wszystkie {products(total)} pasujące do filtrów
            </Anchor>
          )}
          <Anchor component="button" size="sm" c="dimmed" onClick={onClear}>
            Wyczyść zaznaczenie
          </Anchor>
        </Group>
        <Button size="xs" leftSection={<IconEdit size={14} />} onClick={onEdit}>
          Zmień atrybut…
        </Button>
      </Group>
    </Paper>
  )
}
