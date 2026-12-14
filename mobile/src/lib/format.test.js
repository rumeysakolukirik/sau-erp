import { describe, expect, it } from 'vitest';
import { formatDate, formatMoney, formatQty } from './format.js';

describe('biçimlendirme', () => {
  it('Türkçe para biçimi', () => {
    expect(formatMoney(1234567.5)).toBe('1.234.567,50');
    expect(formatMoney('-20', 'TRY')).toBe('-20,00 TRY');
    expect(formatMoney(null)).toBe('—');
  });
  it('miktar ve tarih', () => {
    expect(formatQty('1500.0000')).toBe('1.500');
    expect(formatQty(2.5)).toBe('2,5');
    expect(formatDate('2027-03-01')).toBe('01.03.2027');
  });
});
