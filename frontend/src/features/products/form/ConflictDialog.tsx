import { Alert, Button, Group, Modal, Stack, Table, Text } from '@mantine/core'
import { IconAlertTriangle } from '@tabler/icons-react'

import type { Product } from '../../../api/types'
import { formatDateTime } from '../../../lib/format'
import type { FieldChange } from './formModel'

interface Props {
  current: Product | null
  theirChanges: FieldChange[]
  myChanges: FieldChange[]
  overlapping: string[]
  onLoadTheirs: () => void
  onMerge: () => void
  onClose: () => void
}

/**
 * Shown when saving failed because someone else saved the product first (optimistic locking).
 * Nothing is overwritten automatically; the user decides with both sets of changes in front of them.
 */
export function ConflictDialog({ current, theirChanges, myChanges, overlapping, onLoadTheirs, onMerge, onClose }: Props) {
  return (
    <Modal opened={current !== null} onClose={onClose} size="xl" title="Ktoś zmienił ten produkt w międzyczasie">
      {current && (
        <Stack>
          <Text size="sm">
            Od chwili otwarcia formularza produkt został zapisany przez inną osobę lub zmianę masową (zapis z{' '}
            {formatDateTime(current.updatedAt)}). Twoje zmiany nie zostały zapisane.
          </Text>

          <ChangeTable title="Ich zmiany" changes={theirChanges} />
          <ChangeTable title="Twoje zmiany" changes={myChanges} />

          {overlapping.length > 0 && (
            <Alert color="orange" icon={<IconAlertTriangle />}>
              Te same pola zmieniliście oboje: <b>{overlapping.join(', ')}</b>. Przy łączeniu zostaną Twoje wartości.
              Sprawdź je przed zapisem.
            </Alert>
          )}

          <Group justify="flex-end">
            <Button variant="default" onClick={onLoadTheirs}>
              Odrzuć moje zmiany
            </Button>
            <Button onClick={onMerge}>Połącz zmiany i sprawdź przed zapisem</Button>
          </Group>
        </Stack>
      )}
    </Modal>
  )
}

function ChangeTable({ title, changes }: { title: string; changes: FieldChange[] }) {
  return (
    <Stack gap={4}>
      <Text fw={600} size="sm">
        {title}
      </Text>
      {changes.length === 0 ? (
        <Text size="sm" c="dimmed">
          Brak zmian w polach formularza.
        </Text>
      ) : (
        <Table withTableBorder fz="sm">
          <Table.Thead>
            <Table.Tr>
              <Table.Th w="25%">Pole</Table.Th>
              <Table.Th>Było</Table.Th>
              <Table.Th>Jest</Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {changes.map((change) => (
              <Table.Tr key={change.field}>
                <Table.Td>{change.field}</Table.Td>
                <Table.Td c="dimmed">{change.before}</Table.Td>
                <Table.Td>{change.after}</Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      )}
    </Stack>
  )
}
