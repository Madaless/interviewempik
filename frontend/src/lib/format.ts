const dateTime = new Intl.DateTimeFormat('pl-PL', { dateStyle: 'short', timeStyle: 'short' })
const integer = new Intl.NumberFormat('pl-PL')

export function formatDateTime(iso: string): string {
  return dateTime.format(new Date(iso))
}

export function formatInteger(value: number): string {
  return integer.format(value)
}

/** "1 produkt", "3 produkty", "5 produktów" (Polish plural rules). */
export function pluralize(count: number, one: string, few: string, many: string): string {
  if (count === 1) return one
  const lastDigit = count % 10
  const lastTwo = count % 100
  return lastDigit >= 2 && lastDigit <= 4 && (lastTwo < 12 || lastTwo > 14) ? few : many
}
