import { describe, expect, it } from 'vitest';
import { newIdempotencyKey } from './idempotency.js';

const UUID_V4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

describe('kaydetme anahtarı', () => {
  it('her çağrıda farklı bir UUID üretir', () => {
    const keys = new Set(Array.from({ length: 50 }, () => newIdempotencyKey()));
    expect(keys.size).toBe(50);
    keys.forEach((k) => expect(k).toMatch(UUID_V4));
  });

  it('randomUUID olmayan tarayıcıda da (http) geçerli UUID üretir', () => {
    const source = { getRandomValues: (a) => crypto.getRandomValues(a) };
    expect(newIdempotencyKey(source)).toMatch(UUID_V4);
    expect(newIdempotencyKey(source)).not.toBe(newIdempotencyKey(source));
  });
});
