import { describe, expect, it } from 'vitest';
import { computeWindow } from './virtualWindow.js';

describe('computeWindow', () => {
  const base = { count: 10_000, rowHeight: 36, viewportHeight: 540, overscan: 5 };

  it('başta yalnızca ilk ekran + tampon çizilir', () => {
    const w = computeWindow({ ...base, scrollTop: 0 });
    expect(w).toEqual({ start: 0, end: 20, padTop: 0, padBottom: (10_000 - 20) * 36 });
  });

  it('kaydırınca pencere kayar, toplam yükseklik korunur', () => {
    const w = computeWindow({ ...base, scrollTop: 36 * 5000 });
    expect(w.start).toBe(4995);
    expect(w.end).toBe(5020);
    expect(w.padTop + (w.end - w.start) * 36 + w.padBottom).toBe(10_000 * 36);
  });

  it('sonda taşmaz; boş listede boş pencere', () => {
    const w = computeWindow({ ...base, scrollTop: 36 * 20_000 });
    expect(w.end).toBe(10_000);
    expect(w.padBottom).toBe(0);
    expect(computeWindow({ ...base, count: 0, scrollTop: 0 })).toEqual({ start: 0, end: 0, padTop: 0, padBottom: 0 });
  });
});
