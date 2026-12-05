import {
  Alert,
  Anchor,
  Box,
  Button,
  Grid,
  Group,
  List,
  Loader,
  Modal,
  Paper,
  Progress,
  SegmentedControl,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Title,
  Tooltip,
} from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { IconAlertTriangle, IconArrowLeft } from '@tabler/icons-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'

import { ApiError } from '../../../api/client'
import { useAttributes, useCategories, useCategoryAttributes, useSaveProduct } from '../../../api/queries'
import type { EffectiveAttribute, Product } from '../../../api/types'
import { StatusBadge } from '../../../components/badges'
import { CategorySelect } from '../../../components/CategorySelect'
import { formatDateTime } from '../../../lib/format'
import { lastListUrl } from '../list/useListState'
import { AttributeField } from './AttributeField'
import { ConflictDialog } from './ConflictDialog'
import {
  computeCompleteness,
  diffValues,
  droppedAttributes,
  emptyFormValues,
  mergeValues,
  type ProductFormValues,
  toFormField,
  toFormValues,
  toRequest,
  validateForm,
} from './formModel'
import { useUnsavedChangesGuard } from './useUnsavedChangesGuard'

interface Props {
  /** Null when creating a new product. */
  product: Product | null
}

export function ProductForm({ product }: Props) {
  const navigate = useNavigate()
  const save = useSaveProduct()
  const { data: definitions = [] } = useAttributes()
  const { data: categories = [] } = useCategories()

  // The version this edit is based on; replaced after a save or after resolving a conflict.
  const [base, setBase] = useState<Product | null>(product)
  const [conflict, setConflict] = useState<Product | null>(null)
  const [confirmDrop, setConfirmDrop] = useState(false)
  const [generalError, setGeneralError] = useState<string | null>(null)
  const leavingAfterSave = useRef(false)

  const form = useForm<ProductFormValues>({
    defaultValues: product ? toFormValues(product) : emptyFormValues(),
  })
  const values = useWatch({ control: form.control }) as ProductFormValues

  // Errors are set on submit (client or server side); editing a field takes its error away.
  const { subscribe, getFieldState, clearErrors } = form
  useEffect(
    () =>
      subscribe({
        formState: { values: true },
        callback: ({ name, type }) => {
          if (type !== 'change') return
          const field = name?.match(/^(attributes\.a\d+|[^.]+)/)?.[0]
          if (field && getFieldState(field as never).error) clearErrors(field as never)
        },
      }),
    [subscribe, getFieldState, clearErrors],
  )

  const categoryId = values.categoryId ?? null

  const { data: effective = [], isFetching: attributesLoading } = useCategoryAttributes(categoryId)
  const completeness = computeCompleteness(values, effective)
  const dropped = useMemo(
    () => (attributesLoading ? [] : droppedAttributes(values, effective, definitions)),
    [values, effective, definitions, attributesLoading],
  )

  const guardDialog = useUnsavedChangesGuard(form.formState.isDirty && !save.isPending, leavingAfterSave)

  const labels = {
    categoryPath: (id: number | null) => categories.find((c) => c.id === id)?.path ?? '',
    attributeName: (id: number) => definitions.find((d) => d.id === id)?.name ?? `Atrybut ${id}`,
  }

  function submit() {
    setGeneralError(null)
    form.clearErrors()
    const errors = validateForm(values, effective)
    if (Object.keys(errors).length > 0) {
      for (const [field, message] of Object.entries(errors)) {
        form.setError(field as never, { message })
      }
      notifications.show({ color: 'red', message: 'Popraw zaznaczone pola.' })
      return
    }
    if (dropped.length > 0) {
      setConfirmDrop(true)
      return
    }
    void persist(base?.version)
  }

  async function persist(version: number | undefined) {
    setConfirmDrop(false)
    try {
      const saved = await save.mutateAsync({ id: base?.id ?? null, request: toRequest(values, effective, version) })
      notifications.show({ color: 'green', message: `Zapisano „${saved.name}”.` })
      setBase(saved)
      form.reset(toFormValues(saved))
      if (!product) {
        leavingAfterSave.current = true
        navigate(`/products/${saved.id}`, { replace: true })
      }
    } catch (error) {
      handleSaveError(error)
    }
  }

  function handleSaveError(error: unknown) {
    if (!(error instanceof ApiError)) {
      setGeneralError(String(error))
      return
    }
    if (error.isConflict) {
      setConflict(error.current as Product)
    } else if (error.isValidation) {
      const known = new Set(['ean', 'name', 'categoryId', 'status'])
      const unmatched: string[] = []
      for (const { field, message } of error.fieldErrors) {
        const formField = toFormField(field)
        if (known.has(formField) || formField.startsWith('attributes.a')) {
          form.setError(formField as never, { message })
        } else {
          unmatched.push(message)
        }
      }
      setGeneralError(unmatched.length ? unmatched.join(' ') : 'Serwer odrzucił formularz. Popraw zaznaczone pola.')
    } else {
      setGeneralError(error.message)
    }
  }

  // Conflict resolution, see ConflictDialog.
  const baseValues = base ? toFormValues(base) : emptyFormValues()
  const theirValues = conflict ? toFormValues(conflict) : null
  const merge = theirValues ? mergeValues(baseValues, values, theirValues, labels.attributeName) : null

  function loadTheirs() {
    if (!conflict) return
    setBase(conflict)
    form.reset(toFormValues(conflict))
    setConflict(null)
  }

  function mergeAndReview() {
    if (!conflict || !merge) return
    setBase(conflict)
    // Theirs becomes the new clean state; the merged values show up as this user's pending changes.
    form.reset(toFormValues(conflict))
    form.reset(merge.merged, { keepDefaultValues: true })
    setConflict(null)
    notifications.show({ message: 'Zmiany połączone. Sprawdź formularz i zapisz ponownie.' })
  }

  const required = effective.filter((a) => a.required)
  const optional = effective.filter((a) => !a.required)
  const canActivate = completeness.missing.length === 0

  return (
    <form
      noValidate
      onSubmit={(event) => {
        event.preventDefault()
        submit()
      }}
    >
      <Stack gap="md">
        <Group justify="space-between" align="flex-start">
          <Stack gap={4}>
            <Anchor component={Link} to={lastListUrl()} size="sm">
              <Group gap={4}>
                <IconArrowLeft size={14} /> Lista produktów
              </Group>
            </Anchor>
            <Title order={2}>{base ? base.name : 'Nowy produkt'}</Title>
          </Stack>
        </Group>

        {generalError && (
          <Alert color="red" icon={<IconAlertTriangle />} withCloseButton onClose={() => setGeneralError(null)}>
            {generalError}
          </Alert>
        )}

        <Grid gap="md">
          <Grid.Col span={{ base: 12, md: 8 }}>
            <Stack gap="md">
              <Paper withBorder p="md">
                <Stack>
                  <Title order={4}>Dane podstawowe</Title>
                  <TextInput label="Nazwa" withAsterisk {...form.register('name')} error={form.formState.errors.name?.message} />
                  <SimpleGrid cols={{ base: 1, sm: 2 }}>
                    <TextInput
                      label="EAN"
                      withAsterisk
                      inputMode="numeric"
                      placeholder="8 lub 13 cyfr"
                      {...form.register('ean')}
                      error={form.formState.errors.ean?.message}
                    />
                    <Controller
                      control={form.control}
                      name="categoryId"
                      render={({ field, fieldState }) => (
                        <CategorySelect
                          label="Kategoria"
                          required
                          value={field.value}
                          onChange={field.onChange}
                          error={fieldState.error?.message}
                          withPathDescription
                        />
                      )}
                    />
                  </SimpleGrid>
                </Stack>
              </Paper>

              {dropped.length > 0 && (
                <Alert color="orange" icon={<IconAlertTriangle />} title="Te wartości zostaną usunięte przy zapisie">
                  <Text size="sm" mb="xs">
                    Nowa kategoria nie przewiduje tych atrybutów. Jeśli wrócisz do poprzedniej kategorii przed zapisem,
                    wartości zostaną zachowane.
                  </Text>
                  <List size="sm">
                    {dropped.map((d) => (
                      <List.Item key={d.attributeId}>
                        <b>{d.name}:</b> {d.values.join(', ')}
                      </List.Item>
                    ))}
                  </List>
                </Alert>
              )}

              <Paper withBorder p="md">
                <Stack>
                  <Group justify="space-between">
                    <Title order={4}>Atrybuty</Title>
                    {attributesLoading && <Loader size="xs" />}
                  </Group>
                  {categoryId === null ? (
                    <Text size="sm" c="dimmed">
                      Wybierz kategorię, aby zobaczyć jej atrybuty.
                    </Text>
                  ) : effective.length === 0 && !attributesLoading ? (
                    <Text size="sm" c="dimmed">
                      Ta kategoria nie definiuje atrybutów.
                    </Text>
                  ) : (
                    <>
                      <AttributeGroup title="Wymagane do publikacji" attributes={required} categoryId={categoryId} form={form} />
                      <AttributeGroup title="Opcjonalne" attributes={optional} categoryId={categoryId} form={form} />
                    </>
                  )}
                </Stack>
              </Paper>
            </Stack>
          </Grid.Col>

          <Grid.Col span={{ base: 12, md: 4 }}>
            <Paper withBorder p="md" pos="sticky" top={72}>
              <Stack>
                <Title order={4}>Publikacja</Title>
                <Controller
                  control={form.control}
                  name="status"
                  render={({ field, fieldState }) => (
                    <Stack gap={4}>
                      <SegmentedControl
                        fullWidth
                        value={field.value}
                        onChange={field.onChange}
                        data={[
                          { value: 'DRAFT', label: 'Szkic' },
                          {
                            value: 'ACTIVE',
                            // Activation is only offered once the product is complete; an already active product
                            // keeps the option so that the missing fields are reported instead of a silent switch.
                            disabled: !canActivate && field.value !== 'ACTIVE',
                            label: (
                              <Tooltip label="Uzupełnij wszystkie wymagane atrybuty" disabled={canActivate}>
                                <span>Aktywny</span>
                              </Tooltip>
                            ),
                          },
                        ]}
                      />
                      {fieldState.error && (
                        <Text size="xs" c="red">
                          {fieldState.error.message}
                        </Text>
                      )}
                    </Stack>
                  )}
                />

                <Box>
                  <Group justify="space-between" mb={4}>
                    <Text size="sm">Kompletność</Text>
                    <Text size="sm" fw={600} style={{ fontVariantNumeric: 'tabular-nums' }}>
                      {completeness.filled}/{completeness.required}
                    </Text>
                  </Group>
                  <Progress
                    value={completeness.required === 0 ? 100 : (100 * completeness.filled) / completeness.required}
                    color={canActivate ? 'green' : 'yellow'}
                  />
                  {completeness.missing.length > 0 && (
                    <Text size="xs" c="dimmed" mt={6}>
                      Brakuje: {completeness.missing.map((a) => a.name).join(', ')}
                    </Text>
                  )}
                </Box>

                {values.status === 'ACTIVE' && !canActivate && (
                  <Alert color="red" p="xs">
                    <Text size="xs">
                      Produkt aktywny nie może mieć pustych wymaganych atrybutów. Uzupełnij je albo zmień status na
                      szkic.
                    </Text>
                  </Alert>
                )}

                <Button type="submit" loading={save.isPending} disabled={!form.formState.isDirty && base !== null}>
                  {base ? 'Zapisz zmiany' : 'Utwórz produkt'}
                </Button>

                {base && (
                  <Stack gap={2}>
                    <Group gap="xs">
                      <Text size="xs" c="dimmed">
                        Zapisany status:
                      </Text>
                      <StatusBadge status={base.status} />
                    </Group>
                    <Text size="xs" c="dimmed">
                      Ostatnia zmiana: {formatDateTime(base.updatedAt)} · wersja {base.version}
                    </Text>
                  </Stack>
                )}
              </Stack>
            </Paper>
          </Grid.Col>
        </Grid>
      </Stack>

      <Modal opened={confirmDrop} onClose={() => setConfirmDrop(false)} title="Usunąć wartości spoza kategorii?">
        <Text size="sm">
          Zapis usunie wartości {dropped.length} {dropped.length === 1 ? 'atrybutu' : 'atrybutów'}, których nowa kategoria
          nie przewiduje: {dropped.map((d) => d.name).join(', ')}.
        </Text>
        <Group justify="flex-end" mt="md">
          <Button variant="default" onClick={() => setConfirmDrop(false)}>
            Anuluj
          </Button>
          <Button color="orange" onClick={() => void persist(base?.version)}>
            Usuń i zapisz
          </Button>
        </Group>
      </Modal>

      <ConflictDialog
        current={conflict}
        theirChanges={theirValues ? diffValues(baseValues, theirValues, labels) : []}
        myChanges={diffValues(baseValues, values, labels)}
        overlapping={merge?.overlapping ?? []}
        onLoadTheirs={loadTheirs}
        onMerge={mergeAndReview}
        onClose={() => setConflict(null)}
      />

      {guardDialog}
    </form>
  )
}

function AttributeGroup({ title, attributes, categoryId, form }: {
  title: string
  attributes: EffectiveAttribute[]
  categoryId: number
  form: ReturnType<typeof useForm<ProductFormValues>>
}) {
  if (attributes.length === 0) return null
  return (
    <Stack gap="xs">
      <Text size="sm" fw={600} c="dimmed" tt="uppercase">
        {title}
      </Text>
      <SimpleGrid cols={{ base: 1, sm: 2 }} spacing="md" verticalSpacing="sm">
        {attributes.map((attribute) => (
          <AttributeField key={attribute.id} attribute={attribute} categoryId={categoryId} control={form.control} />
        ))}
      </SimpleGrid>
    </Stack>
  )
}
