import { describe, expect, it } from 'vitest';
import { buildReturnLines, fullReturnQuantities, localIsoDate, returnPreview } from './returnDraft.js';

const lines = [
  { id: 11, quantity: 3, unitPrice: 100, discountRate: 10, vatRate: 20, withholdingRate: null },
  { id: 12, quantity: 1, unitPrice: 1000, discountRate: 0, vatRate: 20, withholdingRate: 50 },
];

describe('iade formu', () => {
  it('boş ve sıfır miktarlar gönderilmez; hiç satır yoksa empty', () => {
    const r = buildReturnLines(lines, { 11: '', 12: '0' });
    expect(r.lines).toEqual([]);
    expect(r.empty).toBe(true);
    expect(r.errors).toEqual({});
  });

  it('faturadaki miktardan fazlası ve geçersiz değer satır hatası verir', () => {
    const r = buildReturnLines(lines, { 11: '4', 12: '-1' });
    expect(Object.keys(r.errors)).toEqual(['11', '12']);
    expect(r.errors[11]).toContain('3');
    expect(r.lines).toEqual([]);
  });

  it('virgüllü ondalık kabul edilir ve istek gövdesi oluşur', () => {
    const r = buildReturnLines(lines, { 11: '1,5' });
    expect(r.lines).toEqual([{ originalLineId: 11, quantity: 1.5 }]);
    expect(r.empty).toBe(false);
  });

  it('Tümünü iade et faturadaki miktarları doldurur', () => {
    expect(fullReturnQuantities(lines)).toEqual({ 11: '3', 12: '1' });
    expect(buildReturnLines(lines, fullReturnQuantities(lines)).lines).toHaveLength(2);
  });

  it('önizleme orijinal fiyat, iskonto, KDV ve tevkifatla hesaplanır (backend iade testiyle aynı: 1 adet = 108)', () => {
    expect(returnPreview(lines, { 11: '1' }).payable).toBe(108);
    const all = returnPreview(lines, { 11: '3', 12: '1' });
    expect(all.net).toBe(1270);
    expect(all.vat).toBe(254);
    expect(all.withholding).toBe(100);
    expect(all.payable).toBe(1424);
  });

  it('yerel tarih UTC ile kaymaz', () => {
    expect(localIsoDate(new Date(2027, 0, 5, 1, 30))).toBe('2027-01-05');
    expect(localIsoDate(new Date(2027, 11, 31, 23, 59))).toBe('2027-12-31');
  });
});
