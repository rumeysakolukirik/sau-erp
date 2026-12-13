import { describe, expect, it } from 'vitest';
import { ApiError, unwrap } from './client.js';

describe('unwrap', () => {
  it('başarılı yanıtta data alanını döner', () => {
    expect(unwrap(200, { success: true, data: [1, 2] })).toEqual([1, 2]);
  });

  it('hata yanıtında backend hata kodunu taşıyan ApiError fırlatır', () => {
    const body = { success: false, error: { code: 'NOT_FOUND', message: 'Birim bulunamadı: 9' }, requestId: 'r-1' };
    try {
      unwrap(404, body);
      expect.unreachable();
    } catch (e) {
      expect(e).toBeInstanceOf(ApiError);
      expect(e.code).toBe('NOT_FOUND');
      expect(e.status).toBe(404);
      expect(e.requestId).toBe('r-1');
    }
  });

  it('gövde yoksa HTTP durum koduyla genel hata üretir', () => {
    expect(() => unwrap(502, null)).toThrowError(ApiError);
    try {
      unwrap(502, null);
    } catch (e) {
      expect(e.code).toBe('HTTP_502');
    }
  });
});
