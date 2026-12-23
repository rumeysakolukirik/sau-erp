import { describe, expect, it } from 'vitest';
import { formatAmount, formatParameter, formatUnit } from './format.js';

describe('formatParameter', () => {
  it('türe göre okunur yazar', () => {
    expect(formatParameter('BOOLEAN', 'false')).toBe('Kapalı');
    expect(formatParameter('DECIMAL', '50000')).toBe('50.000');
    expect(formatParameter('DAY_LIST', '-3,0,7')).toBe('3 gün önce, vade günü, 7 gün sonra');
    expect(formatParameter('CHOICE', 'TICARIFATURA')).toBe('Ticari');
    expect(formatParameter('PREFIX', undefined)).toBe('—');
  });
});

describe('formatAmount ve formatUnit', () => {
  it('tutarı para birimi işaretiyle yazar', () => {
    expect(formatAmount(72720, 'TRY')).toBe('72.720,00 ₺');
    expect(formatAmount('10.5', 'EUR')).toBe('10,50 €');
    expect(formatAmount(1, 'CHF')).toBe('1,00 CHF');
    expect(formatAmount(undefined, 'TRY')).toBe('—');
  });

  it('birim kodunu ve e-Fatura karşılığını aynı adla yazar', () => {
    expect(formatUnit('KOLI')).toBe('koli');
    expect(formatUnit('CT')).toBe('koli');
    expect(formatUnit('C62')).toBe('adet');
    expect(formatUnit('XYZ')).toBe('XYZ');
    expect(formatUnit(undefined)).toBe('');
  });
});
