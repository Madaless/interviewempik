import { TextInput, TreeSelect, type TreeNodeData } from '@mantine/core'
import { useMemo } from 'react'

import { useCategories } from '../api/queries'
import type { Category } from '../api/types'
import { matchesAllWords } from '../lib/text'

interface Props {
  value: number | null
  onChange: (categoryId: number | null) => void
  label?: string
  placeholder?: string
  error?: React.ReactNode
  required?: boolean
  clearable?: boolean
  withPathDescription?: boolean
  w?: number | string
}

/**
 * Category picker shown as a tree. Search matches the full path ("lit kry" finds Książki > Literatura >
 * Kryminał), which matters because leaf names repeat across branches.
 */
export function CategorySelect({ value, onChange, withPathDescription, ...props }: Props) {
  const { data: categories = [], isLoading } = useCategories()
  const { tree, pathById } = useMemo(() => buildTree(categories), [categories])

  if (isLoading) {
    // TreeSelect resolves the label of a preselected value on mount (e.g. a category from a shared link),
    // so it is mounted only once the tree is there.
    return <TextInput label={props.label} placeholder="Wczytywanie…" disabled w={props.w} />
  }

  return (
    <TreeSelect
      {...props}
      data={tree}
      value={value === null ? null : String(value)}
      onChange={(next) => onChange(next ? Number(next) : null)}
      searchable
      filter={(query, node) => matchesAllWords(pathById.get(node.value) ?? '', query)}
      nothingFoundMessage="Brak pasujących kategorii"
      maxDropdownHeight={360}
      description={withPathDescription && value !== null ? pathById.get(String(value)) : undefined}
      comboboxProps={{ width: 'max-content', position: 'bottom-start' }}
    />
  )
}

function buildTree(categories: Category[]) {
  const nodes = new Map<number, TreeNodeData & { children: TreeNodeData[] }>()
  const pathById = new Map<string, string>()
  for (const category of categories) {
    nodes.set(category.id, { value: String(category.id), label: category.name, children: [] })
    pathById.set(String(category.id), category.path)
  }
  const roots: TreeNodeData[] = []
  for (const category of categories) {
    const node = nodes.get(category.id)!
    const parent = category.parentId === undefined ? undefined : nodes.get(category.parentId)
    ;(parent ? parent.children : roots).push(node)
  }
  const sort = (list: TreeNodeData[]) => {
    list.sort((a, b) => String(a.label).localeCompare(String(b.label), 'pl'))
    list.forEach((node) => node.children && sort(node.children))
  }
  sort(roots)
  // Leaves must not carry an empty children array, or they render as expandable.
  for (const node of nodes.values()) {
    if (node.children.length === 0) delete (node as TreeNodeData).children
  }
  return { tree: roots, pathById }
}
