import { Button, Group, SegmentedControl, Select, TextInput } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import { IconSearch, IconX } from '@tabler/icons-react'
import { useEffect, useState } from 'react'

import { useAttributes, useDictionaryValue } from '../../../api/queries'
import { CategorySelect } from '../../../components/CategorySelect'
import { DictionarySelect } from '../../../components/DictionarySelect'
import { hasActiveFilters, type ListState } from './listState'

interface Props {
  state: ListState
  update: (patch: Partial<ListState>, options?: { replace?: boolean }) => void
}

export function ProductFilters({ state, update }: Props) {
  const { data: dictionaryAttributes = [] } = useAttributes('DICTIONARY')
  // After a refresh or from a shared link only the id is in the URL; fetch the label to show it.
  const { data: selectedValue } = useDictionaryValue(
    state.attributeId ?? undefined,
    state.dictionaryValueId ?? undefined,
  )

  return (
    <Group align="flex-end" gap="sm" wrap="wrap">
      <SearchInput value={state.q} onChange={(q) => update({ q }, { replace: true })} />

      <CategorySelect
        label="Kategoria (z podkategoriami)"
        placeholder="Wszystkie"
        value={state.categoryId}
        onChange={(categoryId) => update({ categoryId })}
        clearable
        w={240}
      />

      <div>
        <SegmentedControl
          aria-label="Status"
          value={state.status ?? 'ALL'}
          onChange={(value) => update({ status: value === 'ALL' ? null : (value as ListState['status']) })}
          data={[
            { value: 'ALL', label: 'Wszystkie' },
            { value: 'ACTIVE', label: 'Aktywne' },
            { value: 'DRAFT', label: 'Szkice' },
          ]}
        />
      </div>

      <Select
        label="Atrybut słownikowy"
        placeholder="np. Wydawnictwo"
        data={dictionaryAttributes.map((a) => ({ value: String(a.id), label: a.name }))}
        value={state.attributeId === null ? null : String(state.attributeId)}
        onChange={(id) => update({ attributeId: id ? Number(id) : null })}
        searchable
        clearable
        w={200}
      />
      {state.attributeId !== null && (
        <DictionarySelect
          key={state.attributeId}
          attributeId={state.attributeId}
          label="Wartość"
          placeholder="Wpisz, aby wyszukać"
          value={state.dictionaryValueId !== null && selectedValue ? selectedValue : null}
          onChange={(value) => update({ dictionaryValueId: value?.id ?? null })}
          w={220}
        />
      )}

      {hasActiveFilters(state) && (
        <Button
          variant="subtle"
          leftSection={<IconX size={16} />}
          onClick={() =>
            update({ q: '', categoryId: null, status: null, attributeId: null, dictionaryValueId: null })
          }
        >
          Wyczyść filtry
        </Button>
      )}
    </Group>
  )
}

/**
 * Typing updates the URL after a short pause, not on every key. The input keeps its own text so typing
 * stays responsive, and resyncs when the URL changes from outside (back button, "clear filters").
 */
function SearchInput({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const [text, setText] = useState(value)
  const [debounced] = useDebouncedValue(text, 300)

  // Resync when the URL value changes from outside ("adjusting state during render", no extra effect pass).
  const [lastValue, setLastValue] = useState(value)
  if (value !== lastValue) {
    setLastValue(value)
    if (text.trim() !== value) setText(value)
  }

  // Only the user's typing (debounced) writes back to the URL.
  useEffect(() => {
    if (debounced.trim() !== value) onChange(debounced.trim())
  }, [debounced]) // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <TextInput
      label="Szukaj"
      placeholder="Nazwa lub EAN"
      leftSection={<IconSearch size={16} />}
      value={text}
      onChange={(event) => setText(event.currentTarget.value)}
      w={260}
    />
  )
}
