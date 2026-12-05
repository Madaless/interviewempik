import { type Control, Controller } from 'react-hook-form'

import type { EffectiveAttribute } from '../../../api/types'
import { AttributeValueInput } from '../../../components/AttributeValueInput'
import { attributeKey, type ProductFormValues } from './formModel'

interface Props {
  attribute: EffectiveAttribute
  categoryId: number
  control: Control<ProductFormValues>
}

/** One form field, chosen by attribute type and cardinality; says where an inherited attribute comes from. */
export function AttributeField({ attribute, categoryId, control }: Props) {
  const inherited = attribute.definedInCategoryId !== categoryId

  return (
    <Controller
      control={control}
      name={`attributes.${attributeKey(attribute.id)}`}
      render={({ field, fieldState }) => (
        <AttributeValueInput
          attribute={attribute}
          value={field.value ?? []}
          onChange={field.onChange}
          label={attribute.name}
          description={inherited ? `Dziedziczony z kategorii „${attribute.definedInCategoryName}”` : undefined}
          error={fieldState.error?.message}
          withAsterisk={attribute.required}
        />
      )}
    />
  )
}
