import { expect, it } from 'vitest';
import { isChunkError } from './chunkError.js';

it('paketi indirilemeyen sayfa, kod hatasından ayrılır', () => {
  expect(isChunkError(new TypeError('Failed to fetch dynamically imported module: http://x/assets/a.js'))).toBe(true); // Chrome
  expect(isChunkError(new TypeError('error loading dynamically imported module: http://x/assets/a.js'))).toBe(true); // Firefox
  expect(isChunkError(new TypeError('Importing a module script failed.'))).toBe(true); // Safari
  expect(isChunkError(new TypeError("Cannot read properties of undefined (reading 'map')"))).toBe(false);
});
