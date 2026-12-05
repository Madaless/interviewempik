import { Alert, Button, Center, Loader, Stack, Text } from '@mantine/core'
import { Link, useParams } from 'react-router'

import { ApiError } from '../../../api/client'
import { useProduct } from '../../../api/queries'
import { ProductForm } from './ProductForm'

export function ProductFormPage() {
  const { id } = useParams()
  const productId = id === undefined ? null : Number(id)
  const validId = productId === null || (Number.isSafeInteger(productId) && productId > 0)
  const { data: product, isPending, error } = useProduct(validId ? productId : null)

  if (!validId || (error instanceof ApiError && error.status === 404)) {
    return <NotFound />
  }
  if (error) {
    return (
      <Alert color="red" title="Nie udało się wczytać produktu">
        {error.message}
      </Alert>
    )
  }
  if (productId !== null && isPending) {
    return (
      <Center mih={200}>
        <Loader />
      </Center>
    )
  }
  // key: a fresh form per product, so switching products never mixes their state.
  return <ProductForm key={product?.id ?? 'new'} product={product ?? null} />
}

function NotFound() {
  return (
    <Stack align="center" mt="xl">
      <Text fw={500}>Produkt nie istnieje.</Text>
      <Button component={Link} to="/" variant="light">
        Wróć do listy
      </Button>
    </Stack>
  )
}
