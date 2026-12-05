import { createBrowserRouter } from 'react-router'

import { ProductListPage } from '../features/products/list/ProductListPage'
import { AppLayout } from './AppLayout'

export const router = createBrowserRouter([
  {
    element: <AppLayout />,
    children: [
      { index: true, element: <ProductListPage /> },
      { path: 'products/new', element: <p>Nowy produkt (etap 4)</p> },
      { path: 'products/:id', element: <p>Edycja produktu (etap 4)</p> },
    ],
  },
])
