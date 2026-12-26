import { describe, expect, it } from 'vitest';
import { visibleMenu } from '../components/menu.js';
import { findScreens, plain, recordSources } from './palette.js';

const as = (...roles) => {
  const hasRole = (r) => roles.includes(r);
  return { hasRole, groups: visibleMenu(hasRole) };
};
const labels = ({ groups, hasRole }, text) => findScreens(groups, hasRole, text).map((s) => s.label);

describe('komut paleti', () => {
  it('Türkçe harf ve büyük küçük harf farkı aramayı etkilemez', () => {
    expect(plain('KAÇAK Işığı İÇİN')).toBe('kacak isigi icin');
    expect(labels(as('YONETICI'), 'kacak')).toEqual(['Kaçak Radarı']);
    expect(labels(as('YONETICI'), 'KAÇAK')).toEqual(['Kaçak Radarı']);
  });

  it('yazılan her kelime geçmelidir, sıra önemli değildir', () => {
    expect(labels(as('MUHASEBE'), 'fatura yeni')).toEqual(['Yeni satış faturası']);
  });

  it('kullanıcının açamayacağı ekran ve form çıkmaz', () => {
    expect(labels(as('DEPO'), 'radar')).toEqual([]);
    expect(labels(as('DEPO'), 'yeni')).toEqual(['Yeni ürün', 'Yeni irsaliye']);
  });

  it('kayıt araması iki harften kısa metinde ve yetkisiz listede yapılmaz', () => {
    expect(recordSources(as('MUHASEBE').groups, 'y')).toEqual([]);
    expect(recordSources(as('MUHASEBE').groups, 'yo')).toEqual(['/cari', '/stok/urunler', '/faturalar']);
    expect(recordSources(as('DEPO').groups, 'yo')).toEqual(['/cari', '/stok/urunler']);
  });
});
