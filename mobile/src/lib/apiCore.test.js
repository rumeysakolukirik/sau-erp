import { describe, expect, it, vi } from 'vitest';
import { ApiError, buildUrl, createClient, unwrap } from './apiCore.js';

describe('mobil API çekirdeği', () => {
  it('başarılı zarfın verisini döner, hatada kod ve iz numarasını taşır', () => {
    expect(unwrap(200, { success: true, data: 5 })).toBe(5);
    try {
      unwrap(404, { success: false, error: { code: 'NOT_FOUND', message: 'yok' }, traceId: 't-1' });
      expect.unreachable();
    } catch (e) {
      expect(e).toBeInstanceOf(ApiError);
      expect(e.code).toBe('NOT_FOUND');
      expect(e.traceId).toBe('t-1');
    }
  });

  it('URL oluştururken boş parametreleri atar', () => {
    expect(buildUrl('http://10.0.2.2:8080/', '/parties', { q: 'abc', role: '', page: 0 }))
      .toBe('http://10.0.2.2:8080/api/v1/parties?q=abc&page=0');
  });

  it('token başlığı ekler, 401de oturum yenileme tetiklenir', async () => {
    const fetchImpl = vi.fn().mockResolvedValue({ status: 401, json: async () => ({ success: false, error: { code: 'UNAUTHORIZED', message: 'x' } }) });
    const onUnauthorized = vi.fn();
    const api = createClient({ baseUrl: 'http://h', getToken: async () => 'tkn', onUnauthorized, fetchImpl });

    await expect(api.get('/me')).rejects.toMatchObject({ code: 'UNAUTHORIZED' });
    expect(fetchImpl.mock.calls[0][1].headers.Authorization).toBe('Bearer tkn');
    expect(onUnauthorized).toHaveBeenCalledOnce();
    // Giriş ekranı nedenini gösterebilsin diye sunucunun hatası da iletilir
    expect(onUnauthorized.mock.calls[0][0]).toMatchObject({ code: 'UNAUTHORIZED', message: 'x' });
  });

  it('kaydetme anahtarı verilirse başlıkta gider, verilmezse başlık eklenmez', async () => {
    const fetchImpl = vi.fn().mockResolvedValue({ status: 201, json: async () => ({ success: true, data: {} }) });
    const api = createClient({ baseUrl: 'http://h', fetchImpl });
    await api.post('/payments', { amount: 5 }, { idempotencyKey: 'anahtar-1' });
    await api.post('/payments', { amount: 5 });
    expect(fetchImpl.mock.calls[0][1].headers['Idempotency-Key']).toBe('anahtar-1');
    expect(fetchImpl.mock.calls[1][1].headers).not.toHaveProperty('Idempotency-Key');
  });

  it('ağ hatasında anlaşılır NETWORK hatası', async () => {
    const api = createClient({ baseUrl: 'http://h', fetchImpl: vi.fn().mockRejectedValue(new Error('offline')) });
    await expect(api.get('/me')).rejects.toMatchObject({ code: 'NETWORK', status: 0 });
  });
});
