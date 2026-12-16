import { describe, expect, it } from 'vitest'
import { hundredths, limits, shiftMonth } from './format'

describe('Деньги и доли', () => {
  it('переводит рубли и проценты в сотые без потери копейки', () => {
    expect(hundredths('1,15')).toBe(115)
    expect(hundredths('31 200.5')).toBe(3120050)
    expect(hundredths('0,01')).toBe(1)
  })
  it.each(['', '3,444', '-1', '1e2', 'abc', '9007199254740992'])('отклоняет %s', (input) =>
    expect(hundredths(input)).toBeNaN(),
  )
  it('распределяет остаток по убыванию дробной части и по ID', () => {
    const values = limits(101, [
      { categoryId: 'b', shareBasisPoints: 3333 },
      { categoryId: 'a', shareBasisPoints: 3333 },
      { categoryId: 'c', shareBasisPoints: 3334 },
    ])
    expect(Object.fromEntries(values)).toEqual({ a: 34, b: 33, c: 34 })
  })
})
it('переходит через границу года', () => {
  expect(shiftMonth('2026-12', 1)).toBe('2027-01')
  expect(shiftMonth('2026-01', -1)).toBe('2025-12')
})
