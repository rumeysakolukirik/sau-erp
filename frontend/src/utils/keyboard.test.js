import { describe, expect, it } from 'vitest';
import { afterLineEnter, firstActive, moveActive, withoutBlankTail } from './keyboard.js';

describe('arama listesinde gezinme', () => {
  it('boş aramada hiçbir satır işaretlenmez', () => {
    expect(firstActive('', 5)).toBe(-1);
    expect(firstActive('  ', 5)).toBe(-1);
    expect(firstActive('yoğ', 5)).toBe(0);
    expect(firstActive('yok', 0)).toBe(-1);
  });

  it('ok tuşları uçlarda döner', () => {
    expect(moveActive(-1, 1, 3)).toBe(0);
    expect(moveActive(-1, -1, 3)).toBe(2);
    expect(moveActive(2, 1, 3)).toBe(0);
    expect(moveActive(0, -1, 3)).toBe(2);
    expect(moveActive(0, 1, 0)).toBe(-1);
  });
});

describe('kalemde Enter', () => {
  const product = { id: 1 };

  it('son kalemden sonra yeni kalem açar', () => {
    expect(afterLineEnter([{ product, quantity: '5' }], 0)).toEqual({ line: 1, field: 'product', add: true });
  });

  it('miktar yazılmadıysa kalemde kalır', () => {
    expect(afterLineEnter([{ product, quantity: '' }], 0)).toEqual({ line: 0, field: 'quantity' });
    expect(afterLineEnter([{ product, quantity: '0' }], 0)).toEqual({ line: 0, field: 'quantity' });
  });

  it('aradaki kalemden sonrakine geçer', () => {
    const lines = [{ product, quantity: '5' }, { product, quantity: '2' }, { product: null, quantity: '' }];
    expect(afterLineEnter(lines, 0)).toEqual({ line: 1, field: 'quantity' });
    expect(afterLineEnter(lines, 1)).toEqual({ line: 2, field: 'product' });
  });
});

describe('boş kalan son kalem', () => {
  const full = { product: { id: 1 }, description: 'Yoğurt' };
  const blank = { product: null, description: '' };

  it('kayda gönderilmez', () => {
    expect(withoutBlankTail([full, blank])).toEqual([full]);
    expect(withoutBlankTail([full, full])).toEqual([full, full]);
  });

  it('serbest satır ve tek kalem korunur', () => {
    expect(withoutBlankTail([full, { product: null, description: 'Nakliye' }])).toHaveLength(2);
    expect(withoutBlankTail([blank])).toEqual([blank]);
  });
});
