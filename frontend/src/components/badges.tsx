import { Badge, Tooltip } from '@mantine/core'

import type { CompletenessSummary, ProductStatus } from '../api/types'

export function StatusBadge({ status }: { status: ProductStatus }) {
  return status === 'ACTIVE' ? (
    <Badge color="green" variant="light">
      Aktywny
    </Badge>
  ) : (
    <Badge color="gray" variant="light">
      Szkic
    </Badge>
  )
}

export function CompletenessBadge({ completeness }: { completeness: CompletenessSummary }) {
  const { filled, required } = completeness
  const complete = filled === required
  const color = complete ? 'green' : filled / Math.max(required, 1) >= 0.5 ? 'yellow' : 'red'
  return (
    <Tooltip
      label={
        required === 0
          ? 'Kategoria nie ma wymaganych atrybutów'
          : complete
            ? 'Wszystkie wymagane atrybuty uzupełnione'
            : `Brakuje ${required - filled} z ${required} wymaganych atrybutów`
      }
    >
      <Badge color={color} variant={complete ? 'light' : 'outline'} style={{ fontVariantNumeric: 'tabular-nums' }}>
        {filled}/{required}
      </Badge>
    </Tooltip>
  )
}
