import {
  Alert,
  Button,
  Center,
  CopyButton,
  Group,
  LoadingOverlay,
  Pagination,
  Paper,
  Skeleton,
  Stack,
  Text,
  Title,
} from '@mantine/core'
import { IconAlertCircle, IconCheck, IconLink, IconPlus } from '@tabler/icons-react'
import { Link } from 'react-router'

import { useProductList } from '../../../api/queries'
import { formatInteger, pluralize } from '../../../lib/format'
import { hasActiveFilters, PAGE_SIZE, toApiParams } from './listState'
import { ProductFilters } from './ProductFilters'
import { ProductTable } from './ProductTable'
import { useListState } from './useListState'

export function ProductListPage() {
  const { state, update } = useListState()
  const { data, isPending, isFetching, isError, error, refetch } = useProductList(toApiParams(state))

  const total = data?.totalElements ?? 0
  const from = total === 0 ? 0 : (state.page - 1) * PAGE_SIZE + 1
  const to = Math.min(state.page * PAGE_SIZE, total)

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={2}>Produkty</Title>
        <Button component={Link} to="/products/new" leftSection={<IconPlus size={16} />}>
          Nowy produkt
        </Button>
      </Group>

      <Paper withBorder p="md">
        <ProductFilters state={state} update={update} />
      </Paper>

      <Group justify="space-between" mih={28}>
        <Text size="sm" c="dimmed">
          {data &&
            (total === 0
              ? 'Brak wyników'
              : `${formatInteger(from)}–${formatInteger(to)} z ${formatInteger(total)} ${pluralize(total, 'produktu', 'produktów', 'produktów')}`)}
        </Text>
        <CopyButton value={window.location.href}>
          {({ copied, copy }) => (
            <Button
              variant="subtle"
              size="xs"
              onClick={copy}
              leftSection={copied ? <IconCheck size={14} /> : <IconLink size={14} />}
            >
              {copied ? 'Skopiowano' : 'Kopiuj link do tego widoku'}
            </Button>
          )}
        </CopyButton>
      </Group>

      {isError ? (
        <Alert color="red" icon={<IconAlertCircle />} title="Nie udało się wczytać produktów">
          <Stack gap="xs" align="flex-start">
            <Text size="sm">{error.message}</Text>
            <Button size="xs" variant="light" color="red" onClick={() => refetch()}>
              Spróbuj ponownie
            </Button>
          </Stack>
        </Alert>
      ) : isPending ? (
        <Stack gap={6}>
          {Array.from({ length: 10 }, (_, i) => (
            <Skeleton key={i} height={34} />
          ))}
        </Stack>
      ) : data.items.length === 0 ? (
        <EmptyResult filtered={hasActiveFilters(state)} />
      ) : (
        <Paper withBorder pos="relative">
          {/* Previous page stays visible while the next one loads (keepPreviousData). */}
          <LoadingOverlay visible={isFetching} overlayProps={{ blur: 0, backgroundOpacity: 0.4 }} loaderProps={{ size: 'sm' }} />
          <ProductTable items={data.items} sort={state.sort} onSort={(sort) => update({ sort })} />
        </Paper>
      )}

      {data && data.totalPages > 1 && (
        <Center>
          <Pagination
            total={data.totalPages}
            value={state.page}
            onChange={(page) => {
              update({ page })
              window.scrollTo({ top: 0 })
            }}
            siblings={2}
          />
        </Center>
      )}
    </Stack>
  )
}

function EmptyResult({ filtered }: { filtered: boolean }) {
  return (
    <Paper withBorder p="xl">
      <Stack align="center" gap="xs">
        <Text fw={500}>{filtered ? 'Żaden produkt nie pasuje do filtrów' : 'Katalog jest pusty'}</Text>
        <Text size="sm" c="dimmed">
          {filtered ? 'Zmień lub wyczyść filtry.' : 'Dodaj pierwszy produkt.'}
        </Text>
      </Stack>
    </Paper>
  )
}
