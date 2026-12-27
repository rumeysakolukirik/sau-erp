import { describe, expect, it } from 'vitest';
import { parseMoney } from './money.js';

describe('elle yazılan tutar', () => {
  it('binlik noktayı ondalık sanmaz', () => {
    expect(parseMoney('1.250')).toBe(1250);
    expect(parseMoney('1.250,50')).toBe(1250.5);
    expect(parseMoney('1.234.567,89')).toBe(1234567.89);
  });
  it('kuruşu virgülle de noktayla da okur', () => {
    expect(parseMoney('1250,5')).toBe(1250.5);
    expect(parseMoney('1250.50')).toBe(1250.5);
    expect(parseMoney(' 95 ')).toBe(95);
  });
  it('boş, sıfır, eksi veya belirsiz yazımda null döner', () => {
    for (const t of ['', undefined, '0', '0,00', '-5', '1,250.50', '12,345', '1.25.0', 'abc', '1e3']) {
      expect(parseMoney(t), String(t)).toBeNull();
    }
  });
});
