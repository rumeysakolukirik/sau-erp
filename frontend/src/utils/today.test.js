import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const src = fileURLToPath(new URL('..', import.meta.url));
const sources = readdirSync(src, { recursive: true }).map(String).filter((f) => /\.jsx?$/.test(f) && !f.includes('.test.'));

// PR #37 aynı satırların yanını değiştiriyor; o birleşince bu iki ekran da düzeltilip liste boşaltılacak
const waiting = ['pages/finance/AgingPage.jsx', 'pages/stock/StockOperationsPage.jsx'];

describe('bugünün tarihi', () => {
  // toISOString UTC'ye çevirir: Türkiye'de gece 00.00-03.00 arasında dünün tarihini verir. localIsoDate kullanılmalı.
  it('bekleyen iki ekran dışında toISOString ile hesaplanmaz', () => {
    expect(sources.length).toBeGreaterThan(50);
    expect(sources.filter((f) => !waiting.includes(f) && /\.toISOString\(\)/.test(readFileSync(join(src, f), 'utf8')))).toEqual([]);
  });
});
