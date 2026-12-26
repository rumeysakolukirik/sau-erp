import { describe, expect, it } from 'vitest';
import { parseMoney, totalsByCurrency } from './money.js';

describe('parseMoney', () => {
  it('Türkçe yazılmış tutarı okur', () => {
    expect(parseMoney('1.234,56')).toBe(1234.56);
    expect(parseMoney('1.234.567,8')).toBe(1234567.8);
    expect(parseMoney(' 12500 ')).toBe(12500);
    expect(parseMoney('-950,25')).toBe(-950.25);
    expect(parseMoney('95.5')).toBe(95.5);
  });

  it('kuruş en çok iki hane olduğundan 1.500 bin beş yüzdür', () => {
    expect(parseMoney('1.500')).toBe(1500);
  });

  it('boş ve okunamayan yazım 0 sayılmaz', () => {
    for (const text of ['', '  ', null, undefined, 'bin lira', '1,234.56', '12.34.56', '1,2345']) {
      expect(parseMoney(text)).toBeNull();
    }
  });
});

describe('totalsByCurrency', () => {
  it('farklı para birimlerini birbirine eklemez', () => {
    expect(totalsByCurrency([
      { amount: 1000, currencyCode: 'TRY' },
      { amount: '500.25', currencyCode: 'USD' },
      { amount: 250, currencyCode: 'TRY' },
    ])).toEqual([['TRY', 1250], ['USD', 500.25]]);
    expect(totalsByCurrency([])).toEqual([]);
  });
});
