import { Input, SegmentedControl, TagsInput, TextInput } from '@mantine/core'

import type { AttributeDefinition, DictionaryValue } from '../api/types'
import { DictionarySelect } from './DictionarySelect'

/** Numbers are edited as text (decimal comma, partial input); booleans and dictionary values keep their type. */
export type AttributeInputValue = string | boolean | DictionaryValue

interface Props {
  attribute: AttributeDefinition
  value: AttributeInputValue[]
  onChange: (value: AttributeInputValue[]) => void
  label?: React.ReactNode
  description?: React.ReactNode
  error?: React.ReactNode
  withAsterisk?: boolean
}

/**
 * Input for the values of one attribute, chosen by its type and cardinality. Shared by the product form and the
 * bulk change, so a value is entered the same way everywhere.
 */
export function AttributeValueInput({ attribute, value, onChange, ...common }: Props) {
  const strings = value.filter((v): v is string => typeof v === 'string')

  switch (attribute.type) {
    case 'TEXT':
      return attribute.multiValued ? (
        <TagsInput {...common} placeholder="Wpisz i naciśnij Enter" value={strings} onChange={onChange} clearable />
      ) : (
        <TextInput {...common} value={strings[0] ?? ''} onChange={(e) => onChange([e.currentTarget.value])} />
      )

    case 'NUMBER':
      return attribute.multiValued ? (
        <TagsInput {...common} placeholder="Wpisz liczbę i naciśnij Enter" value={strings} onChange={onChange} />
      ) : (
        <TextInput
          {...common}
          inputMode="decimal"
          placeholder="np. 12,5"
          value={strings[0] ?? ''}
          onChange={(e) => onChange([e.currentTarget.value])}
        />
      )

    case 'BOOLEAN': {
      const current = value[0]
      return (
        <Input.Wrapper {...common}>
          <div>
            <SegmentedControl
              size="xs"
              value={current === true ? 'true' : current === false ? 'false' : ''}
              onChange={(v) => onChange(v === '' ? [] : [v === 'true'])}
              data={[
                { value: '', label: 'Brak' },
                { value: 'true', label: 'Tak' },
                { value: 'false', label: 'Nie' },
              ]}
            />
          </div>
        </Input.Wrapper>
      )
    }

    case 'DICTIONARY': {
      const selected = value.filter((v): v is DictionaryValue => typeof v === 'object')
      return attribute.multiValued ? (
        <DictionarySelect
          {...common}
          multiple
          creatable
          attributeId={attribute.id}
          placeholder="Wyszukaj lub dodaj"
          value={selected}
          onChange={onChange}
        />
      ) : (
        <DictionarySelect
          {...common}
          creatable
          attributeId={attribute.id}
          placeholder="Wyszukaj lub dodaj"
          value={selected[0] ?? null}
          onChange={(v) => onChange(v ? [v] : [])}
        />
      )
    }
  }
}
