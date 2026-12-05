import { AppShell, Group, Title } from '@mantine/core'
import { Link, Outlet } from 'react-router'

export function AppLayout() {
  return (
    <AppShell header={{ height: 56 }} padding="md">
      <AppShell.Header>
        <Group h="100%" px="md">
          <Link to="/" style={{ color: 'inherit', textDecoration: 'none' }}>
            <Title order={3}>Katalog produktów</Title>
          </Link>
        </Group>
      </AppShell.Header>
      <AppShell.Main>
        <Outlet />
      </AppShell.Main>
    </AppShell>
  )
}
