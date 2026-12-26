import { describe, expect, it } from 'vitest';
import { nextRate } from './rateSuggestion.js';

describe('nextRate', () => {
  it('boş kutuyu öneriyle doldurur', () => {
    expect(nextRate('', null, 42.1)).toBe(42.1);
    expect(nextRate(undefined, null, 42.1)).toBe(42.1);
  });

  it('elle yazılan ve kayıttan gelen kuru değiştirmez', () => {
    expect(nextRate('41.5', null, 42.1)).toBe('41.5');
    expect(nextRate('41.5', 42.1, 43.05)).toBe('41.5');
  });

  it('tarih değişince önceki önerinin yerine yenisini yazar', () => {
    expect(nextRate(42.1, 42.1, 43.05)).toBe(43.05);
    expect(nextRate('42.10', 42.1, 43.05)).toBe(43.05);
  });

  it('öneri yoksa kutuyu elle girişe boş bırakır', () => {
    expect(nextRate('', null, undefined)).toBe('');
    expect(nextRate(42.1, 42.1, undefined)).toBe('');
    expect(nextRate('41.5', 42.1, undefined)).toBe('41.5');
  });
});
