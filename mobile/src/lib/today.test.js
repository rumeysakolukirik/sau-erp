import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { localIsoDate } from './format.js';

const src = fileURLToPath(new URL('..', import.meta.url));
const sources = readdirSync(src, { recursive: true }).map(String).filter((f) => f.endsWith('.js') && !f.includes('.test.'));

describe('bugünün tarihi', () => {
  it('telefonun saat dilimindeki gün yazılır', () => {
    expect(localIsoDate(new Date(2027, 0, 5, 0, 30))).toBe('2027-01-05');
    expect(localIsoDate(new Date(2027, 11, 31, 23, 59))).toBe('2027-12-31');
  });
  // toISOString UTC'ye çevirir: Türkiye'de gece 00.00-03.00 arasında dünün tarihini verir
  it('hiçbir ekranda toISOString ile hesaplanmaz', () => {
    expect(sources.length).toBeGreaterThan(20);
    expect(sources.filter((f) => /\.toISOString\(\)/.test(readFileSync(join(src, f), 'utf8')))).toEqual([]);
  });
});
