import { describe, expect, it } from 'vitest'

import type { AttributeDefinition, EffectiveAttribute, Product } from '../../../api/types'
import {
  computeCompleteness,
  diffValues,
  droppedAttributes,
  emptyFormValues,
  isValidEan,
  mergeValues,
  parseNumber,
  toFormField,
  toFormValues,
  toRequest,
  validateForm,
  type ProductFormValues,
} from './formModel'

function attribute(id: number, type: EffectiveAttribute['type'], required = false): EffectiveAttribute {
  return {
    id,
    code: `attr_${id}`,
    name: `Atrybut ${id}`,
    type,
    multiValued: false,
    required,
    definedInCategoryId: 1,
    definedInCategoryName: 'Root',
  }
}

const brand = attribute(1, 'DICTIONARY', true)
const weight = attribute(2, 'NUMBER', true)
const color = attribute(3, 'TEXT')
const effective = [brand, weight, color]
const definitions: AttributeDefinition[] = [...effective, attribute(9, 'BOOLEAN')]

function values(patch: Partial<ProductFormValues> = {}): ProductFormValues {
  return {
    ean: '5900000000008',
    name: 'Produkt',
    categoryId: 10,
    status: 'DRAFT',
    attributes: { a1: [{ id: 100, value: 'Acme' }], a2: ['12,5'], a3: ['czerwony'] },
    ...patch,
  }
}

describe('isValidEan', () => {
  it('accepts EAN-13 and EAN-8 with a correct check digit', () => {
    expect(isValidEan('5900000000008')).toBe(true)
    expect(isValidEan('4006381333931')).toBe(true)
    expect(isValidEan('96385074')).toBe(true)
  })

  it('rejects a wrong check digit, wrong length and non-digits', () => {
    expect(isValidEan('5900000000001')).toBe(false)
    expect(isValidEan('590000000000')).toBe(false)
    expect(isValidEan('59000000000a8')).toBe(false)
  })
})

describe('parseNumber', () => {
  it('accepts a decimal comma and spaces as thousand separators', () => {
    expect(parseNumber('12,5')).toBe(12.5)
    expect(parseNumber(' 1 200 ')).toBe(1200)
    expect(parseNumber('-3.25')).toBe(-3.25)
  })

  it('rejects partial or non-numeric input', () => {
    expect(parseNumber('12,')).toBeNull()
    expect(parseNumber('abc')).toBeNull()
    expect(parseNumber('')).toBeNull()
  })
})

describe('toFormValues / toRequest', () => {
  it('round-trips a product and sends only attributes of the current category', () => {
    const product = {
      id: 1,
      ean: '5900000000008',
      name: 'Produkt',
      categoryId: 10,
      status: 'ACTIVE',
      version: 3,
      attributes: [
        { attributeId: 1, values: [{ id: 100, value: 'Acme' }] },
        { attributeId: 2, values: [12.5] },
        { attributeId: 9, values: [true] },
      ],
    } as unknown as Product

    const form = toFormValues(product)
    expect(form.attributes.a2).toEqual(['12,5'])

    expect(toRequest(form, effective, 3)).toEqual({
      ean: '5900000000008',
      name: 'Produkt',
      categoryId: 10,
      status: 'ACTIVE',
      attributes: [
        { attributeId: 1, values: [100] },
        { attributeId: 2, values: [12.5] },
      ],
      version: 3,
    })
  })

  it('leaves out empty values', () => {
    const request = toRequest(values({ attributes: { a1: [], a2: ['  '], a3: ['x'] } }), effective)
    expect(request.attributes).toEqual([{ attributeId: 3, values: ['x'] }])
  })
})

describe('computeCompleteness', () => {
  it('counts filled required attributes and lists the missing ones', () => {
    const result = computeCompleteness(values({ attributes: { a1: [{ id: 100, value: 'Acme' }], a2: [' '] } }), effective)
    expect(result.filled).toBe(1)
    expect(result.required).toBe(2)
    expect(result.missing.map((a) => a.id)).toEqual([2])
  })

  it('counts false as a filled boolean', () => {
    const flag = attribute(4, 'BOOLEAN', true)
    expect(computeCompleteness(values({ attributes: { a4: [false] } }), [flag]).filled).toBe(1)
  })
})

describe('validateForm', () => {
  it('has no errors for a valid draft', () => {
    expect(validateForm(values(), effective)).toEqual({})
  })

  it('reports basic fields', () => {
    const errors = validateForm(values({ ean: '123', name: ' ', categoryId: null }), effective)
    expect(Object.keys(errors).sort()).toEqual(['categoryId', 'ean', 'name'])
  })

  it('lets a draft miss required attributes but not an active product', () => {
    const incomplete = { attributes: { a1: [], a2: ['5'] } }
    expect(validateForm(values({ ...incomplete, status: 'DRAFT' }), effective)).toEqual({})
    expect(validateForm(values({ ...incomplete, status: 'ACTIVE' }), effective)).toEqual({
      'attributes.a1': 'Pole wymagane dla produktu aktywnego.',
    })
  })

  it('rejects a number that does not parse', () => {
    expect(validateForm(values({ attributes: { a1: [{ id: 1, value: 'A' }], a2: ['12,'] } }), effective)).toEqual({
      'attributes.a2': 'Wartość musi być liczbą.',
    })
  })
})

describe('droppedAttributes', () => {
  it('lists filled values the new category does not define', () => {
    const form = values({ attributes: { a1: [{ id: 100, value: 'Acme' }], a9: [true], a3: [''] } })
    expect(droppedAttributes(form, [brand], definitions)).toEqual([
      { attributeId: 9, name: 'Atrybut 9', values: ['Tak'] },
    ])
  })
})

describe('toFormField', () => {
  it('maps attribute errors from the server to form fields', () => {
    expect(toFormField('attributes.12')).toBe('attributes.a12')
    expect(toFormField('ean')).toBe('ean')
  })
})

describe('diffValues', () => {
  it('lists changed fields with readable values', () => {
    const labels = { categoryPath: (id: number | null) => `Kat ${id}`, attributeName: (id: number) => `Atrybut ${id}` }
    const changes = diffValues(values(), values({ name: 'Nowa nazwa', attributes: { ...values().attributes, a3: [] } }), labels)
    expect(changes).toEqual([
      { field: 'Nazwa', before: 'Produkt', after: 'Nowa nazwa' },
      { field: 'Atrybut 3', before: 'czerwony', after: '—' },
    ])
  })
})

describe('mergeValues', () => {
  const name = (id: number) => `Atrybut ${id}`
  const base = values()

  it('keeps their changes and re-applies mine on top', () => {
    const mine = values({ attributes: { ...base.attributes, a3: ['niebieski'] } })
    const theirs = values({ name: 'Ich nazwa' })

    const { merged, overlapping } = mergeValues(base, mine, theirs, name)

    expect(merged.name).toBe('Ich nazwa')
    expect(merged.attributes.a3).toEqual(['niebieski'])
    expect(overlapping).toEqual([])
  })

  it('reports fields both sides changed differently, with mine winning', () => {
    const mine = values({ name: 'Moja nazwa', status: 'ACTIVE' })
    const theirs = values({ name: 'Ich nazwa', status: 'ACTIVE' })

    const { merged, overlapping } = mergeValues(base, mine, theirs, name)

    expect(merged.name).toBe('Moja nazwa')
    // Same change on both sides is not a conflict.
    expect(overlapping).toEqual(['Nazwa'])
  })

  it('does not revert an attribute only they changed', () => {
    const mine = values({ ean: '96385074' })
    const theirs = values({ attributes: { ...base.attributes, a2: ['99'] } })

    const { merged } = mergeValues(base, mine, theirs, name)

    expect(merged.ean).toBe('96385074')
    expect(merged.attributes.a2).toEqual(['99'])
  })

  it('treats whitespace-only differences as no change', () => {
    const mine = values({ name: '  Produkt ' })
    const theirs = values({ name: 'Ich nazwa' })
    expect(mergeValues(base, mine, theirs, name).merged.name).toBe('Ich nazwa')
  })

  it('applies an attribute I cleared', () => {
    const mine = values({ attributes: { ...base.attributes, a3: [] } })
    expect(mergeValues(base, mine, base, name).merged.attributes.a3).toEqual([])
  })
})

describe('emptyFormValues', () => {
  it('starts as a draft', () => {
    expect(emptyFormValues().status).toBe('DRAFT')
  })
})
