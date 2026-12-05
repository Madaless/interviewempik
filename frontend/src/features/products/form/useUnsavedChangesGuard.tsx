import { Button, Group, Modal, Text } from '@mantine/core'
import { type RefObject, useEffect } from 'react'
import { useBlocker } from 'react-router'

/**
 * Warns before leaving a form with unsaved changes: in-app navigation shows a dialog,
 * closing or reloading the tab triggers the browser's own prompt.
 */
export function useUnsavedChangesGuard(dirty: boolean, bypass: RefObject<boolean>) {
  const blocker = useBlocker(
    // bypass: set right before navigating away after a successful save, when the form state is not reset yet.
    ({ currentLocation, nextLocation }) =>
      dirty && !bypass.current && currentLocation.pathname !== nextLocation.pathname,
  )

  useEffect(() => {
    if (!dirty) return
    const handler = (event: BeforeUnloadEvent) => event.preventDefault()
    window.addEventListener('beforeunload', handler)
    return () => window.removeEventListener('beforeunload', handler)
  }, [dirty])

  const dialog = (
    <Modal opened={blocker.state === 'blocked'} onClose={() => blocker.reset?.()} title="Niezapisane zmiany">
      <Text size="sm">Masz niezapisane zmiany. Jeśli wyjdziesz, zostaną utracone.</Text>
      <Group justify="flex-end" mt="md">
        <Button variant="default" onClick={() => blocker.reset?.()}>
          Zostań
        </Button>
        <Button color="red" onClick={() => blocker.proceed?.()}>
          Wyjdź bez zapisywania
        </Button>
      </Group>
    </Modal>
  )
  return dialog
}
