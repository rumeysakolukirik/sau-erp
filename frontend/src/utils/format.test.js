import { describe, expect, it } from 'vitest';
import { formatParameter } from './format.js';

describe('formatParameter', () => {
  it('türe göre okunur yazar', () => {
    expect(formatParameter('BOOLEAN', 'false')).toBe('Kapalı');
    expect(formatParameter('DECIMAL', '50000')).toBe('50.000');
    expect(formatParameter('DAY_LIST', '-3,0,7')).toBe('3 gün önce, vade günü, 7 gün sonra');
    expect(formatParameter('CHOICE', 'TICARIFATURA')).toBe('Ticari');
    expect(formatParameter('PREFIX', undefined)).toBe('—');
  });
});
