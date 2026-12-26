import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const src = fileURLToPath(new URL('..', import.meta.url));
const sources = readdirSync(src, { recursive: true }).map(String).filter((f) => /\.jsx?$/.test(f) && !f.includes('.test.'));

describe('bugünün tarihi', () => {
  // toISOString UTC'ye çevirir: Türkiye'de gece 00.00-03.00 arasında dünün tarihini verir. localIsoDate kullanılmalı.
  it('hiçbir ekranda toISOString ile hesaplanmaz', () => {
    expect(sources.length).toBeGreaterThan(50);
    expect(sources.filter((f) => /\.toISOString\(\)/.test(readFileSync(join(src, f), 'utf8')))).toEqual([]);
  });
});
