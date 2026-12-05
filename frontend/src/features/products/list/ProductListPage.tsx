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
import { useState } from 'react'
import { Link } from 'react-router'

import { useProductList } from '../../../api/queries'
import { formatInteger, pluralize } from '../../../lib/format'
import { BulkChangeModal } from '../../bulk/BulkChangeModal'
import { BulkSelectionBar } from '../../bulk/BulkSelectionBar'
import { type BulkSelection, EMPTY_SELECTION, filterKey, selectionSize, toggleIds } from '../../bulk/bulkModel'
import { hasActiveFilters, PAGE_SIZE, toApiParams } from './listState'
import { ProductFilters } from './ProductFilters'
import { ProductTable } from './ProductTable'
import { useListState } from './useListState'

export function ProductListPage() {
  const { state, update } = useListState()
  const { data, isPending, isFetching, isError, error, refetch } = useProductList(toApiParams(state))

  // Selection lives in memory, not in the URL: it is a step of an action, not a view worth sharing.
  const [selection, setSelection] = useState<BulkSelection>(EMPTY_SELECTION)
  const [bulkOpened, setBulkOpened] = useState(false)
  // Other filters would make "selected" mean different products, so changing them clears the selection.
  const currentFilterKey = filterKey(state)
  const [selectionFilterKey, setSelectionFilterKey] = useState(currentFilterKey)
  if (currentFilterKey !== selectionFilterKey) {
    setSelectionFilterKey(currentFilterKey)
    setSelection(EMPTY_SELECTION)
  }
  const pageIds = data?.items.map((p) => p.id) ?? []
  const isSelected = (id: number) => selection.kind === 'filter' || selection.ids.has(id)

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

      {selectionSize(selection) > 0 && (
        <BulkSelectionBar
          selection={selection}
          total={total}
          pageFullySelected={pageIds.length > 0 && pageIds.every(isSelected)}
          onSelectAllMatching={() => setSelection({ kind: 'filter', total })}
          onClear={() => setSelection(EMPTY_SELECTION)}
          onEdit={() => setBulkOpened(true)}
        />
      )}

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
          <ProductTable
            items={data.items}
            sort={state.sort}
            onSort={(sort) => update({ sort })}
            isSelected={isSelected}
            onSelect={(ids, selected) => setSelection(toggleIds(selection, ids, selected, pageIds))}
          />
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
      <BulkChangeModal
        opened={bulkOpened}
        onClose={() => setBulkOpened(false)}
        selection={selection}
        listState={state}
      />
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
