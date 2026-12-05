import { Alert, Button, Group, Modal, SegmentedControl, Select, Stack, Text } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { IconInfoCircle } from '@tabler/icons-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'

import { ApiError } from '../../api/client'
import { useAttributes, useSubmitBulkChange } from '../../api/queries'
import type { AttributeType } from '../../api/types'
import { AttributeValueInput } from '../../components/AttributeValueInput'
import { formatInteger, pluralize } from '../../lib/format'
import type { ListState } from '../products/list/listState'
import { type BulkDraft, type BulkSelection, selectionSize, toBulkRequest, validateDraft } from './bulkModel'

interface Props {
  opened: boolean
  onClose: () => void
  selection: BulkSelection
  listState: ListState
}

const TYPE_LABELS: Record<AttributeType, string> = {
  TEXT: 'tekst',
  NUMBER: 'liczba',
  BOOLEAN: 'tak/nie',
  DICTIONARY: 'słownik',
}

const EMPTY_DRAFT: BulkDraft = { attribute: null, operation: 'SET', values: [] }

export function BulkChangeModal({ opened, onClose, selection, listState }: Props) {
  const { data: attributes = [] } = useAttributes()
  const submit = useSubmitBulkChange()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<BulkDraft>(EMPTY_DRAFT)
  const [error, setError] = useState<string | null>(null)
  const count = selectionSize(selection)

  function close() {
    setDraft(EMPTY_DRAFT)
    setError(null)
    onClose()
  }

  async function confirm() {
    const problem = draft.attribute ? validateDraft(draft) : 'Wybierz atrybut.'
    setError(problem)
    if (problem) return
    try {
      const job = await submit.mutateAsync(toBulkRequest(draft, selection, listState))
      close()
      navigate(`/bulk-changes/${job.id}`)
    } catch (e) {
      const message = e instanceof ApiError ? (e.fieldErrors[0]?.message ?? e.message) : String(e)
      notifications.show({ color: 'red', title: 'Nie udało się uruchomić zmiany', message })
    }
  }

  return (
    <Modal opened={opened} onClose={close} title="Zmiana masowa" size="lg">
      <Stack>
        <Text size="sm">
          Zmiana obejmie{' '}
          <b>
            {formatInteger(count)} {pluralize(count, 'produkt', 'produkty', 'produktów')}
          </b>
          {selection.kind === 'filter' && ' – wszystkie pasujące do bieżących filtrów w chwili uruchomienia'}.
        </Text>

        <Select
          label="Atrybut"
          placeholder="Wyszukaj atrybut"
          searchable
          data={attributes.map((a) => ({
            value: String(a.id),
            label: `${a.name} (${TYPE_LABELS[a.type]}${a.multiValued ? ', wiele wartości' : ''})`,
          }))}
          value={draft.attribute ? String(draft.attribute.id) : null}
          onChange={(id) => {
            setError(null)
            setDraft({ ...draft, attribute: attributes.find((a) => String(a.id) === id) ?? null, values: [] })
          }}
          nothingFoundMessage="Brak atrybutu"
        />

        <SegmentedControl
          value={draft.operation}
          onChange={(operation) => {
            setError(null)
            setDraft({ ...draft, operation: operation as BulkDraft['operation'] })
          }}
          data={[
            { value: 'SET', label: 'Ustaw wartość' },
            { value: 'CLEAR', label: 'Wyczyść wartość' },
          ]}
        />

        {draft.attribute && draft.operation === 'SET' && (
          <AttributeValueInput
            key={draft.attribute.id}
            attribute={draft.attribute}
            label="Nowa wartość"
            description={draft.attribute.multiValued ? 'Zastąpi wszystkie dotychczasowe wartości.' : undefined}
            value={draft.values}
            onChange={(values) => {
              setError(null)
              setDraft({ ...draft, values })
            }}
            error={error}
          />
        )}
        {error && !(draft.attribute && draft.operation === 'SET') && (
          <Text size="sm" c="red">
            {error}
          </Text>
        )}

        <Alert color="blue" variant="light" icon={<IconInfoCircle />}>
          Produkty, których kategoria nie ma tego atrybutu, oraz produkty aktywne, które straciłyby wymagany
          atrybut, zostaną pominięte. Po zakończeniu zobaczysz, które i dlaczego.
        </Alert>

        <Group justify="flex-end">
          <Button variant="default" onClick={close}>
            Anuluj
          </Button>
          <Button onClick={confirm} loading={submit.isPending}>
            Zmień {formatInteger(count)} {pluralize(count, 'produkt', 'produkty', 'produktów')}
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
