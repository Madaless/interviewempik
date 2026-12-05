import { Input, SegmentedControl, TagsInput, TextInput } from '@mantine/core'
import { type Control, Controller } from 'react-hook-form'

import type { DictionaryValue, EffectiveAttribute } from '../../../api/types'
import { DictionarySelect } from '../../../components/DictionarySelect'
import { attributeKey, type FormAttributeValue, type ProductFormValues } from './formModel'

interface Props {
  attribute: EffectiveAttribute
  categoryId: number
  control: Control<ProductFormValues>
}

/** One form field, chosen by attribute type and cardinality. */
export function AttributeField({ attribute, categoryId, control }: Props) {
  const inherited = attribute.definedInCategoryId !== categoryId
  const description = inherited ? `Dziedziczony z kategorii „${attribute.definedInCategoryName}”` : undefined
  const label = attribute.name

  return (
    <Controller
      control={control}
      name={`attributes.${attributeKey(attribute.id)}`}
      render={({ field, fieldState }) => {
        const values: FormAttributeValue[] = field.value ?? []
        const common = {
          label,
          description,
          error: fieldState.error?.message,
          withAsterisk: attribute.required,
        }
        const strings = values.filter((v): v is string => typeof v === 'string')

        switch (attribute.type) {
          case 'TEXT':
            return attribute.multiValued ? (
              <TagsInput {...common} placeholder="Wpisz i naciśnij Enter" value={strings} onChange={field.onChange} clearable />
            ) : (
              <TextInput {...common} value={strings[0] ?? ''} onChange={(e) => field.onChange([e.currentTarget.value])} />
            )

          case 'NUMBER':
            return attribute.multiValued ? (
              <TagsInput {...common} placeholder="Wpisz liczbę i naciśnij Enter" value={strings} onChange={field.onChange} />
            ) : (
              <TextInput
                {...common}
                inputMode="decimal"
                placeholder="np. 12,5"
                value={strings[0] ?? ''}
                onChange={(e) => field.onChange([e.currentTarget.value])}
              />
            )

          case 'BOOLEAN': {
            const current = values[0]
            return (
              <Input.Wrapper {...common}>
                <div>
                  <SegmentedControl
                    size="xs"
                    value={current === true ? 'true' : current === false ? 'false' : ''}
                    onChange={(v) => field.onChange(v === '' ? [] : [v === 'true'])}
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
            const selected = values.filter((v): v is DictionaryValue => typeof v === 'object')
            return attribute.multiValued ? (
              <DictionarySelect
                {...common}
                multiple
                creatable
                attributeId={attribute.id}
                placeholder="Wyszukaj lub dodaj"
                value={selected}
                onChange={field.onChange}
              />
            ) : (
              <DictionarySelect
                {...common}
                creatable
                attributeId={attribute.id}
                placeholder="Wyszukaj lub dodaj"
                value={selected[0] ?? null}
                onChange={(v) => field.onChange(v ? [v] : [])}
              />
            )
          }
        }
      }}
    />
  )
}
