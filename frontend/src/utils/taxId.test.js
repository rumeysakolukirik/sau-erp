import { describe, expect, it } from 'vitest';
import { isValidTckn, isValidVkn, taxIdError } from './taxId.js';

describe('VKN / TCKN', () => {
  it('backend testleriyle aynı geçerli/geçersiz VKN örnekleri', () => {
    for (const v of ['1234567890', '9876543217', '4567890128', '2222222224', '1357924685']) {
      expect(isValidVkn(v)).toBe(true);
    }
    for (const v of ['1234567891', '123456789', '12345A7890', '']) {
      expect(isValidVkn(v)).toBe(false);
    }
  });

  it('TCKN kontrol haneleri', () => {
    expect(isValidTckn('10000000146')).toBe(true);
    expect(isValidTckn('12345678950')).toBe(true);
    expect(isValidTckn('11111111111')).toBe(true);
    expect(isValidTckn('10000000147')).toBe(false);
    expect(isValidTckn('01234567890')).toBe(false);
  });

  it('kişi türüne göre mesaj', () => {
    expect(taxIdError('CORPORATE', '1234567890')).toBeNull();
    expect(taxIdError('CORPORATE', '10000000146')).toMatch(/VKN/);
    expect(taxIdError('INDIVIDUAL', '100 000 001 46')).toBeNull();
    expect(taxIdError('INDIVIDUAL', '')).toBe('VKN/TCKN zorunludur');
  });
});
