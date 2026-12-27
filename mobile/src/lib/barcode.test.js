import { describe, expect, it } from 'vitest';
import { exactProduct } from './barcode.js';

const p10 = { id: 10, code: 'URN-10', barcode: '8690000000109' };
const p1 = { id: 1, code: 'URN-1', barcode: '8690000000017' };

describe('okutulan barkod', () => {
  it('yalnızca benzeyen tek sonuç doğru ürün sayılmaz', () => {
    expect(exactProduct([p10], 'URN-1')).toBeNull();
  });
  it('birden çok sonuçta birebir eşleşen bulunur', () => {
    expect(exactProduct([p10, p1], 'URN-1')).toBe(p1);
    expect(exactProduct([p10, p1], ' 8690000000109 ')).toBe(p10);
  });
  it('sonuç yoksa null', () => {
    expect(exactProduct([], 'x')).toBeNull();
  });
});
