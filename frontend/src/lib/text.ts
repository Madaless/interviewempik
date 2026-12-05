/** Every word of the query must appear in the text, in any order and case: "lit kry" matches "Literatura > Kryminał". */
export function matchesAllWords(text: string, query: string): boolean {
  const haystack = text.toLocaleLowerCase('pl')
  return query
    .toLocaleLowerCase('pl')
    .split(/\s+/)
    .filter(Boolean)
    .every((word) => haystack.includes(word))
}
