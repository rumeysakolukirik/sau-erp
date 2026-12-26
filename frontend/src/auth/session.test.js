import { describe, expect, it, vi } from 'vitest';
import { createTokenProvider } from './session.js';

function fakeKeycloak(updateToken, refreshToken = 'r') {
  return { token: 'taze', refreshToken, updateToken: vi.fn(updateToken), login: vi.fn() };
}

describe('oturum yenileme', () => {
  it('yenilenen tokenı döner', async () => {
    const kc = fakeKeycloak(async () => true);
    await expect(createTokenProvider(kc)()).resolves.toBe('taze');
    expect(kc.updateToken).toHaveBeenCalledWith(30);
  });

  it('ağ kesintisinde giriş sayfasına atmaz, anlaşılır hata verir', async () => {
    const kc = fakeKeycloak(async () => { throw new TypeError('Failed to fetch'); });
    await expect(createTokenProvider(kc)()).rejects.toThrow('Kimlik sunucusuna ulaşılamadı');
    expect(kc.login).not.toHaveBeenCalled();
  });

  it('Keycloak geçici olarak 503 dönerse de sayfada kalır', async () => {
    const kc = fakeKeycloak(async () => { throw Object.assign(new Error('x'), { response: { status: 503 } }); });
    await expect(createTokenProvider(kc)()).rejects.toThrow('Kimlik sunucusuna ulaşılamadı');
    expect(kc.login).not.toHaveBeenCalled();
  });

  it('oturum gerçekten bittiyse girişe yönlendirir', async () => {
    const kc = fakeKeycloak(async () => { throw Object.assign(new Error('x'), { response: { status: 400 } }); });
    await expect(createTokenProvider(kc)()).rejects.toThrow('Oturum süresi doldu');
    expect(kc.login).toHaveBeenCalledOnce();
  });

  it('yenileme tokenı yoksa girişe yönlendirir', async () => {
    const kc = fakeKeycloak(async () => true, null);
    await expect(createTokenProvider(kc)()).rejects.toThrow('Oturum süresi doldu');
    expect(kc.login).toHaveBeenCalledOnce();
  });
});
