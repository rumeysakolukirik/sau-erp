import { describe, expect, it } from 'vitest';
import { createQueryRunner, INITIAL } from './queryRunner.js';

function setup() {
  const box = { state: INITIAL };
  const runner = createQueryRunner((update) => { box.state = typeof update === 'function' ? update(box.state) : update; });
  return { box, runner };
}
const deferred = () => {
  const d = {};
  d.promise = new Promise((resolve, reject) => { Object.assign(d, { resolve, reject }); });
  return d;
};

describe('mobil veri çekme', () => {
  it('geç gelen eski yanıt yeni aramanın sonucunu ezmez', async () => {
    const { box, runner } = setup();
    const old = deferred();
    const next = deferred();
    const first = runner.run(() => old.promise);
    const second = runner.run(() => next.promise);
    next.resolve('yeni');
    await second;
    old.resolve('eski');
    await first;
    expect(box.state).toEqual({ data: 'yeni', error: null, loading: false, refreshing: false });
  });

  it('sorgu değişince önceki sorgunun verisi ekranda kalmaz', async () => {
    const { box, runner } = setup();
    await runner.run(async () => ['ürün']);
    const next = deferred();
    const pending = runner.run(() => next.promise);
    expect(box.state).toEqual(INITIAL);
    next.reject(new Error('yok'));
    await pending;
    expect(box.state).toMatchObject({ data: null, loading: false, error: { message: 'yok' } });
  });

  it('ekrana dönünce sessizce yenilenir: veri kalır, yenileme simgesi çıkmaz', async () => {
    const { box, runner } = setup();
    await runner.run(async () => 100);
    const next = deferred();
    const pending = runner.run(() => next.promise, 'silent');
    expect(box.state).toEqual({ data: 100, error: null, loading: false, refreshing: false });
    next.resolve(40);
    await pending;
    expect(box.state.data).toBe(40);
  });

  it('aşağı çekince simge görünür; hata olursa eski veri hatayla birlikte kalır', async () => {
    const { box, runner } = setup();
    await runner.run(async () => 100);
    const next = deferred();
    const pending = runner.run(() => next.promise, 'refresh');
    expect(box.state).toMatchObject({ data: 100, refreshing: true });
    next.reject(new Error('ağ'));
    await pending;
    expect(box.state).toMatchObject({ data: 100, refreshing: false, error: { message: 'ağ' } });
  });
});
