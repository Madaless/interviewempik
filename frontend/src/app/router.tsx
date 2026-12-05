import { createBrowserRouter } from 'react-router'

import { AppLayout } from './AppLayout'

export const router = createBrowserRouter([
  {
    element: <AppLayout />,
    children: [
      { index: true, element: <p>Lista produktów (etap 4)</p> },
      { path: 'products/new', element: <p>Nowy produkt (etap 4)</p> },
      { path: 'products/:id', element: <p>Edycja produktu (etap 4)</p> },
    ],
  },
])
