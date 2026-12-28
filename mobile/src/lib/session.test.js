import { describe, expect, it, vi } from 'vitest';
import { createTokenGetter, needsRefresh, sessionEnded, withTimeout } from './session.js';

const now = () => Math.floor(Date.now() / 1000);
const fresh = () => ({ accessToken: 'yeni', refreshToken: 'r', issuedAt: now(), expiresIn: 300 });
const stale = () => ({ accessToken: 'eski', refreshToken: 'r', issuedAt: now() - 400, expiresIn: 300 });

function setup(token, refreshImpl) {
  const ref = { current: token };
  const refresh = vi.fn(refreshImpl ?? (async () => { ref.current = fresh(); }));
  const onSessionEnded = vi.fn(async () => { ref.current = null; });
  return { refresh, onSessionEnded, getToken: createTokenGetter({ current: () => ref.current, refresh, onSessionEnded }) };
}

describe('mobil oturum', () => {
  it('5 dakikalık token son 30 saniyesine kadar yenilenmez', () => {
    expect(needsRefresh({ issuedAt: 1000, expiresIn: 300 }, 1269)).toBe(false);
    expect(needsRefresh({ issuedAt: 1000, expiresIn: 300 }, 1270)).toBe(true);
  });

  it('geçerli token için Keycloak çağrılmaz', async () => {
    const s = setup(fresh());
    await expect(s.getToken()).resolves.toBe('yeni');
    expect(s.refresh).not.toHaveBeenCalled();
  });

  it('aynı anda gelen istekler tek yenileme yapar', async () => {
    const s = setup(stale());
    await expect(Promise.all([s.getToken(), s.getToken(), s.getToken()])).resolves.toEqual(['yeni', 'yeni', 'yeni']);
    expect(s.refresh).toHaveBeenCalledOnce();
  });

  it('ağ kesintisi oturumu kapatmaz; sonraki istek yeniden dener', async () => {
    const s = setup(stale(), async () => { throw new TypeError('Network request failed'); });
    await expect(s.getToken()).rejects.toMatchObject({ code: 'NETWORK', status: 0 });
    expect(s.onSessionEnded).not.toHaveBeenCalled();
    await expect(s.getToken()).rejects.toMatchObject({ code: 'NETWORK' });
    expect(s.refresh).toHaveBeenCalledTimes(2);
  });

  it('Keycloak reddederse oturum kapanır', async () => {
    const s = setup(stale(), async () => { throw Object.assign(new Error('x'), { code: 'invalid_grant' }); });
    await expect(s.getToken()).resolves.toBeNull();
    expect(s.onSessionEnded).toHaveBeenCalledOnce();
    expect(sessionEnded(new TypeError('Network request failed'))).toBe(false);
  });

  it('yanıt vermeyen sunucu sonsuza kadar beklenmez', async () => {
    await expect(withTimeout(new Promise(() => {}), 10)).rejects.toMatchObject({ code: 'NETWORK' });
    await expect(withTimeout(Promise.resolve(5), 1000)).resolves.toBe(5);
    await expect(withTimeout(Promise.reject(new Error('dns')), 1000)).rejects.toThrow('dns');
  });
});
