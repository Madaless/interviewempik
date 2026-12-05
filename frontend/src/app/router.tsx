import { createBrowserRouter } from 'react-router'

import { ProductFormPage } from '../features/products/form/ProductFormPage'
import { ProductListPage } from '../features/products/list/ProductListPage'
import { AppLayout } from './AppLayout'

export const router = createBrowserRouter([
  {
    element: <AppLayout />,
    children: [
      { index: true, element: <ProductListPage /> },
      { path: 'products/new', element: <ProductFormPage /> },
      { path: 'products/:id', element: <ProductFormPage /> },
    ],
  },
])
