import { MultiSelect, Select } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import { notifications } from '@mantine/notifications'
import { useMemo, useState } from 'react'

import { ApiError } from '../api/client'
import { useCreateDictionaryValue, useDictionarySearch } from '../api/queries'
import type { DictionaryValue } from '../api/types'

const CREATE_OPTION = '__create__'

interface CommonProps {
  attributeId: number
  label?: React.ReactNode
  description?: React.ReactNode
  placeholder?: string
  error?: React.ReactNode
  required?: boolean
  withAsterisk?: boolean
  /** Offer "+ Add «text»" when the typed value is not in the dictionary. */
  creatable?: boolean
  w?: number | string
}

type Props =
  | (CommonProps & { multiple?: false; value: DictionaryValue | null; onChange: (value: DictionaryValue | null) => void })
  | (CommonProps & { multiple: true; value: DictionaryValue[]; onChange: (value: DictionaryValue[]) => void })

/**
 * Picker for dictionaries with tens of thousands of values: options are searched on the server
 * (debounced, only after the dropdown is opened), never loaded in full.
 */
export function DictionarySelect(props: Props) {
  const { attributeId, creatable, multiple } = props
  const [search, setSearch] = useState('')
  const [opened, setOpened] = useState(false)
  const [debouncedSearch] = useDebouncedValue(search.trim(), 250)

  const selected = useMemo<DictionaryValue[]>(
    () => (props.multiple ? props.value : props.value ? [props.value] : []),
    [props.multiple, props.value],
  )
  // In single mode the input shows the selected label; searching for it would only return that one value.
  const query = !multiple && selected[0]?.value === debouncedSearch ? '' : debouncedSearch
  const { data: results = [], isFetching } = useDictionarySearch(attributeId, query, opened)
  const create = useCreateDictionaryValue(attributeId)

  const data = useMemo(() => {
    const byId = new Map<number, DictionaryValue>()
    ;[...selected, ...results].forEach((v) => byId.set(v.id, v))
    const options = [...byId.values()].map((v) => ({ value: String(v.id), label: v.value }))
    const typed = search.trim()
    const exists = [...byId.values()].some((v) => normalize(v.value) === normalize(typed))
    if (creatable && typed && !exists && !isFetching) {
      options.push({ value: CREATE_OPTION, label: `+ Dodaj „${typed}”` })
    }
    return options
  }, [selected, results, search, creatable, isFetching])

  const lookup = (id: string): DictionaryValue | undefined =>
    [...selected, ...results].find((v) => String(v.id) === id)

  async function createValue(): Promise<DictionaryValue | null> {
    const typed = search.trim()
    try {
      const created = await create.mutateAsync(typed)
      if (!created.created) {
        notifications.show({ message: `Wartość „${created.value}” już istniała, wybrano istniejącą.` })
      }
      return { id: created.id, value: created.value }
    } catch (error) {
      notifications.show({
        color: 'red',
        title: 'Nie udało się dodać wartości',
        message: error instanceof ApiError ? (error.fieldErrors[0]?.message ?? error.message) : String(error),
      })
      return null
    }
  }

  const common = {
    label: props.label,
    description: props.description,
    placeholder: props.placeholder,
    error: props.error,
    required: props.required,
    withAsterisk: props.withAsterisk,
    w: props.w,
    data,
    searchable: true,
    searchValue: search,
    onSearchChange: setSearch,
    // Server-side search already filtered the options.
    filter: ({ options }: { options: unknown[] }) => options as never,
    onDropdownOpen: () => setOpened(true),
    onDropdownClose: () => setOpened(false),
    nothingFoundMessage: isFetching ? 'Szukam…' : 'Brak wyników',
    disabled: create.isPending,
  }

  if (props.multiple) {
    return (
      <MultiSelect
        {...common}
        value={props.value.map((v) => String(v.id))}
        onChange={async (ids) => {
          const next = ids.filter((id) => id !== CREATE_OPTION).map(lookup).filter((v) => v !== undefined)
          if (ids.includes(CREATE_OPTION)) {
            const created = await createValue()
            if (created && !next.some((v) => v.id === created.id)) next.push(created)
            setSearch('')
          }
          props.onChange(next)
        }}
      />
    )
  }

  return (
    <Select
      {...common}
      clearable
      value={props.value ? String(props.value.id) : null}
      onChange={async (id) => {
        if (id === CREATE_OPTION) {
          const created = await createValue()
          if (created) {
            props.onChange(created)
            setSearch(created.value)
          }
          return
        }
        props.onChange(id === null ? null : (lookup(id) ?? null))
      }}
    />
  )
}

/** Same rule as the backend: ignore case and whitespace differences. */
function normalize(text: string): string {
  return text.normalize('NFC').replace(/\s+/g, ' ').trim().toLocaleLowerCase()
}
