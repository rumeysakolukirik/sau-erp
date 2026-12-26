import { describe, expect, it } from 'vitest';
import { dateRangeError, EMPTY_INVOICE_FILTERS, invoiceListParams, presetRange } from './invoiceFilters.js';

describe('fatura listesi filtreleri', () => {
  it('boş filtreler parametreye eklenmez, arama metni kırpılır', () => {
    expect(invoiceListParams(EMPTY_INVOICE_FILTERS, 0)).toEqual({ page: 0, size: 20 });
    expect(invoiceListParams({ q: '  kırtasiye ', status: 'DRAFT', from: '2027-01-01', to: '' }, 2)).toEqual({
      page: 2,
      size: 20,
      q: 'kırtasiye',
      status: 'DRAFT',
      from: '2027-01-01',
    });
  });

  it('ters tarih aralığı hata verir, eşit veya tek uçlu aralık geçerlidir', () => {
    expect(dateRangeError('2027-02-01', '2027-01-31')).toContain('sonra olamaz');
    expect(dateRangeError('2027-01-31', '2027-01-31')).toBeNull();
    expect(dateRangeError('2027-01-01', '')).toBeNull();
    expect(dateRangeError('', '')).toBeNull();
  });

  it('hazır aralıklar ay sonunu ve yıl geçişini doğru hesaplar', () => {
    expect(presetRange('thisMonth', new Date(2028, 1, 10))).toEqual({ from: '2028-02-01', to: '2028-02-29' });
    expect(presetRange('lastMonth', new Date(2027, 0, 15))).toEqual({ from: '2026-12-01', to: '2026-12-31' });
    expect(presetRange('thisYear', new Date(2027, 5, 1))).toEqual({ from: '2027-01-01', to: '2027-12-31' });
    expect(presetRange('none')).toEqual({ from: '', to: '' });
  });

  it('gece yarısından hemen sonra yerel tarih kullanılır (UTC bir önceki güne kaymaz)', () => {
    expect(presetRange('thisMonth', new Date(2027, 2, 1, 0, 30))).toEqual({ from: '2027-03-01', to: '2027-03-31' });
  });
});
