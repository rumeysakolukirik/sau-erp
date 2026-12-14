import { defineConfig } from 'vitest/config';

// Yalnızca saf JS modülleri (src/lib) Node'da test edilir; ekranlar CI'da "expo export" ile derlenerek doğrulanır.
export default defineConfig({
  test: { include: ['src/lib/**/*.test.js'], environment: 'node' },
});
