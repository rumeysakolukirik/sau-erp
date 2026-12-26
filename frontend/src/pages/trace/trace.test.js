import { describe, expect, it } from 'vitest';
import { documentLink, explanation, lineType } from './trace.js';

describe('Neden bu rakam?', () => {
  it('yetkisi olan belgeye gider, olmayana bağlantı verilmez', () => {
    expect(documentLink({ type: 'INVOICE', id: 7, number: 'SAU1', restricted: false })).toEqual({ label: 'Satış faturası SAU1', to: '/faturalar/7' });
    expect(documentLink({ type: 'INVOICE', restricted: true })).toEqual({ label: 'Satış faturası (görme yetkiniz yok)' });
    expect(documentLink(undefined)).toBeNull();
  });

  it('açıklama, listeye sığmayan eski hareketleri de sayar', () => {
    expect(explanation({ kind: 'STOCK', lines: [{}, {}], earlierCount: 3 })).toContain('5 stok hareketinin');
    expect(explanation({ kind: 'STOCK', lines: [], earlierCount: 0 })).toContain('hareket yok');
  });

  it('hareket türü ekrana göre okunur', () => {
    expect(lineType('PARTY_BALANCE', 'COLLECTION')).toBe('Tahsilat');
    expect(lineType('STOCK', 'WASTE')).toBe('Fire (imha)');
  });
});
