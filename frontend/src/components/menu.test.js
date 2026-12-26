import { describe, expect, it } from 'vitest';
import { breadcrumb, MENU, visibleMenu } from './menu.js';

describe('menü', () => {
  it('her öğe tek bir grupta ve yollar tekil', () => {
    const paths = MENU.flatMap((g) => g.items.map((m) => m.to));
    expect(new Set(paths).size).toBe(paths.length);
  });

  it('depo rolü finans ve raporları görmez, boş gruplar gizlenir', () => {
    const depo = visibleMenu((r) => r === 'DEPO');
    const titles = depo.map((g) => g.title);
    expect(titles).not.toContain('Finans');
    expect(titles).not.toContain('Raporlar');
    expect(depo.flatMap((g) => g.items.map((m) => m.label))).toContain('Stok İşlemleri');
  });

  it('bölge müdürü stok ekranlarını görür, cari ve belgeleri görmez', () => {
    const labels = visibleMenu((r) => r === 'BOLGE_MUDURU').flatMap((g) => g.items.map((m) => m.label));
    expect(labels).toContain('Partiler ve SKT');
    expect(labels).toContain('Transferler');
    expect(labels).not.toContain('Cari Hesaplar');
    expect(labels).not.toContain('İrsaliyeler');
  });

  it('yol: alt sayfada en uzun eşleşme, grup adı tekrarlanmaz', () => {
    expect(breadcrumb('/finans/hesaplar/5')).toEqual(['Finans', 'Kasa ve Banka']);
    expect(breadcrumb('/finans/yaslandirma')).toEqual(['Cari', 'Yaşlandırma']);
    expect(breadcrumb('/raporlar')).toEqual(['Raporlar']);
    expect(breadcrumb('/')).toEqual([]);
  });
});
