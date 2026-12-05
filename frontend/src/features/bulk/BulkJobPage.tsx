import {
  Alert,
  Anchor,
  Badge,
  Button,
  Center,
  Group,
  Loader,
  Pagination,
  Paper,
  Progress,
  SimpleGrid,
  Stack,
  Table,
  Text,
  Title,
} from '@mantine/core'
import { IconAlertCircle, IconArrowLeft } from '@tabler/icons-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'

import { useBulkJob, useBulkSkipped } from '../../api/queries'
import type { BulkJob, BulkJobStatus } from '../../api/types'
import { formatDateTime, formatInteger } from '../../lib/format'
import { lastListUrl } from '../products/list/useListState'

const STATUS: Record<BulkJobStatus, { label: string; color: string }> = {
  QUEUED: { label: 'W kolejce', color: 'gray' },
  RUNNING: { label: 'W toku', color: 'blue' },
  COMPLETED: { label: 'Zakończona', color: 'green' },
  FAILED: { label: 'Przerwana', color: 'red' },
}

/**
 * Progress and outcome of a bulk change. It has its own URL, so it survives a refresh and the user can leave
 * and come back: the job runs on the server either way.
 */
export function BulkJobPage() {
  const id = Number(useParams().id)
  const { data: job, isError, error } = useBulkJob(id)

  return (
    <Stack gap="md" maw={960}>
      <Anchor component={Link} to={lastListUrl()} size="sm">
        <Group gap={4}>
          <IconArrowLeft size={14} /> Lista produktów
        </Group>
      </Anchor>

      {isError ? (
        <Alert color="red" icon={<IconAlertCircle />} title="Nie udało się wczytać zmiany masowej">
          {error.message}
        </Alert>
      ) : !job ? (
        <Center p="xl">
          <Loader />
        </Center>
      ) : (
        <JobDetails job={job} />
      )}
    </Stack>
  )
}

function JobDetails({ job }: { job: BulkJob }) {
  const finished = job.status === 'COMPLETED' || job.status === 'FAILED'
  const percent = job.total === 0 ? 100 : Math.round((job.processed / job.total) * 100)
  const status = STATUS[job.status]

  return (
    <>
      <Group justify="space-between" align="flex-start">
        <Stack gap={4}>
          <Title order={2}>Zmiana masowa #{job.id}</Title>
          <Text>
            {job.operation === 'SET' ? (
              <>
                Ustaw <b>{job.attributeName}</b> = <b>{job.values.join(', ')}</b>
              </>
            ) : (
              <>
                Wyczyść <b>{job.attributeName}</b>
              </>
            )}
            {' · '}
            {job.selection === 'FILTER' ? 'produkty pasujące do filtrów' : 'zaznaczone produkty'}
          </Text>
          <Text size="xs" c="dimmed">
            Uruchomiona {formatDateTime(job.createdAt)}
            {job.finishedAt && ` · zakończona ${formatDateTime(job.finishedAt)}`}
          </Text>
        </Stack>
        <Badge color={status.color} size="lg" variant="light">
          {status.label}
        </Badge>
      </Group>

      <Paper withBorder p="md">
        <Stack gap="xs">
          <Group justify="space-between">
            <Text size="sm" fw={500}>
              Przetworzono {formatInteger(job.processed)} z {formatInteger(job.total)}
            </Text>
            <Text size="sm" c="dimmed">
              {percent}%
            </Text>
          </Group>
          <Progress value={percent} animated={!finished} color={job.status === 'FAILED' ? 'red' : undefined} />
          {!finished && (
            <Text size="xs" c="dimmed">
              Zmiana działa na serwerze. Możesz zamknąć tę stronę i wrócić do niej później.
            </Text>
          )}
        </Stack>
      </Paper>

      {job.status === 'FAILED' && (
        <Alert color="red" icon={<IconAlertCircle />} title="Zmiana została przerwana">
          {job.error} Zmienione dotąd produkty ({formatInteger(job.updated)}) pozostają zmienione.
        </Alert>
      )}

      <SimpleGrid cols={3}>
        <Stat label="Zmienione" value={job.updated} color="green" />
        <Stat label="Bez zmian (wartość już była)" value={job.unchanged} color="gray" />
        <Stat label="Pominięte" value={job.skipped} color={job.skipped > 0 ? 'orange' : 'gray'} />
      </SimpleGrid>

      {job.skippedByReason.length > 0 && (
        <Paper withBorder p="md">
          <Stack gap="sm">
            <Title order={4}>Pominięte produkty</Title>
            {job.skippedByReason.map((r) => (
              <Text key={r.reason} size="sm">
                <b>{formatInteger(r.count)}</b> – {r.message}
              </Text>
            ))}
            {finished && <SkippedTable jobId={job.id} total={job.skipped} />}
          </Stack>
        </Paper>
      )}

      {finished && (
        <Group>
          <Button component={Link} to={lastListUrl()} variant="light">
            Wróć do listy
          </Button>
        </Group>
      )}
    </>
  )
}

function Stat({ label, value, color }: { label: string; value: number; color: string }) {
  return (
    <Paper withBorder p="md">
      <Text size="xs" c="dimmed" tt="uppercase" fw={600}>
        {label}
      </Text>
      <Text size="xl" fw={700} c={color} style={{ fontVariantNumeric: 'tabular-nums' }}>
        {formatInteger(value)}
      </Text>
    </Paper>
  )
}

const SKIPPED_PAGE_SIZE = 20

function SkippedTable({ jobId, total }: { jobId: number; total: number }) {
  const [page, setPage] = useState(1)
  const { data } = useBulkSkipped(jobId, page - 1, true)
  const pages = Math.ceil(total / SKIPPED_PAGE_SIZE)

  return (
    <Stack gap="xs">
      <Table striped verticalSpacing={4}>
        <Table.Thead>
          <Table.Tr>
            <Table.Th>Produkt</Table.Th>
            <Table.Th>EAN</Table.Th>
            <Table.Th>Powód</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {data?.items.map((item) => (
            <Table.Tr key={item.productId}>
              <Table.Td>
                {item.name ? (
                  <Anchor component={Link} to={`/products/${item.productId}`} size="sm">
                    {item.name}
                  </Anchor>
                ) : (
                  <Text size="sm" c="dimmed">
                    #{item.productId} (usunięty)
                  </Text>
                )}
              </Table.Td>
              <Table.Td>
                <Text size="sm" ff="monospace">
                  {item.ean}
                </Text>
              </Table.Td>
              <Table.Td>
                <Text size="sm">{item.message}</Text>
              </Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
      </Table>
      {pages > 1 && <Pagination size="sm" total={pages} value={page} onChange={setPage} />}
    </Stack>
  )
}
