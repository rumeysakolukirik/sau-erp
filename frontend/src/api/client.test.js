import { afterEach, describe, expect, it, vi } from 'vitest';
import { api, ApiError, configureAuth, unwrap } from './client.js';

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
      expect(e.traceId).toBeUndefined();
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

describe('nginx yanıtı', () => {
  it('dosya sınırı aşılınca (413, JSON olmayan gövde) nedeni söyler', () => {
    expect(() => unwrap(413, null)).toThrowError('Dosya çok büyük: en fazla 10 MB yüklenebilir');
  });
});

describe('api istemcisi ve kimlik', () => {
  afterEach(() => {
    configureAuth();
    vi.unstubAllGlobals();
  });

  function stubFetch(status, body) {
    const fetchMock = vi.fn().mockResolvedValue({ status, json: async () => body });
    vi.stubGlobal('fetch', fetchMock);
    return fetchMock;
  }

  it('token sağlayıcı varsa Authorization: Bearer başlığı ekler', async () => {
    const fetchMock = stubFetch(200, { success: true, data: { username: 'satis' } });
    configureAuth({ getToken: async () => 'abc.def.ghi' });

    const me = await api.get('/me');

    expect(me.username).toBe('satis');
    const [url, options] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/v1/me');
    expect(options.headers.Authorization).toBe('Bearer abc.def.ghi');
  });

  it('kaydetme anahtarı verilirse Idempotency-Key başlığıyla gider', async () => {
    const fetchMock = vi.fn().mockResolvedValue({ status: 201, json: async () => ({ success: true, data: {} }) });
    vi.stubGlobal('fetch', fetchMock);
    await api.post('/payments', { amount: 5 }, { idempotencyKey: 'anahtar-1' });
    await api.post('/payments', { amount: 5 });
    expect(fetchMock.mock.calls[0][1].headers['Idempotency-Key']).toBe('anahtar-1');
    expect(fetchMock.mock.calls[1][1].headers).not.toHaveProperty('Idempotency-Key');
  });

  it('iptal sinyali fetch çağrısına iletilir', async () => {
    const fetchMock = vi.fn().mockResolvedValue({ status: 200, json: async () => ({ success: true, data: [] }) });
    vi.stubGlobal('fetch', fetchMock);
    const { signal } = new AbortController();
    await api.get('/parties', { q: 'a' }, { signal });
    expect(fetchMock.mock.calls[0][1].signal).toBe(signal);
  });

  it('401 yanıtında onUnauthorized çağrılır ve UNAUTHORIZED hatası fırlar', async () => {
    stubFetch(401, { success: false, error: { code: 'UNAUTHORIZED', message: 'Oturum açmanız gerekiyor' } });
    const onUnauthorized = vi.fn();
    configureAuth({ getToken: async () => 't', onUnauthorized });

    await expect(api.get('/definitions/units')).rejects.toMatchObject({ code: 'UNAUTHORIZED', status: 401 });
    expect(onUnauthorized).toHaveBeenCalledOnce();
  });

  it('dosya açılamazsa sunucunun hata mesajı gösterilir', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: false, status: 403, json: async () => ({ success: false, error: { code: 'FORBIDDEN', message: 'Bu dosyayı açma yetkiniz yok' } }),
    }));
    await expect(api.openBlob('/attachments/5')).rejects.toMatchObject({ code: 'FORBIDDEN', message: 'Bu dosyayı açma yetkiniz yok' });
  });
});
