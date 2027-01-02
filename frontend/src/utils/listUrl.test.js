import { describe, expect, it } from 'vitest';
import { backToList, listSearch, readListUrl } from './listUrl.js';

const DEFAULTS = { q: '', role: '', active: 'true' };
const read = (search) => readListUrl(new URLSearchParams(search), DEFAULTS);

describe('liste adresi', () => {
  it('varsayılan liste adresi kirletmez', () => {
    expect(listSearch(DEFAULTS, 0, DEFAULTS)).toBe('');
    expect(read('')).toEqual({ query: DEFAULTS, page: 0 });
  });

  it('filtre ve sayfa adrese yazılıp aynı haliyle okunur', () => {
    const query = { q: 'Çağrı & Oğulları %20', role: 'CUSTOMER', active: 'false' };
    expect(read(listSearch(query, 2, DEFAULTS))).toEqual({ query, page: 2 });
  });

  it('"Tümü" seçimi yeniden açılınca "Aktif"e dönmez', () => {
    const search = listSearch({ ...DEFAULTS, active: '' }, 0, DEFAULTS);
    expect(search).toBe('active=');
    expect(read(search).query.active).toBe('');
  });

  it('arama metni kırpılır, adresteki sayfa 1’den başlar', () => {
    expect(listSearch({ ...DEFAULTS, q: '  vida ' }, 1, DEFAULTS)).toBe('q=vida&sayfa=2');
  });

  it('bozuk sayfa ilk sayfayı açar, bilinmeyen parametre yok sayılır', () => {
    for (const bad of ['0', '-3', 'abc', '1.5', '99999999']) expect(read(`sayfa=${bad}`).page).toBe(0);
    expect(read('baska=1').query).toEqual(DEFAULTS);
  });
});

describe('listeye dön', () => {
  it('listeden gelindiyse filtreyi korur, doğrudan açıldıysa yalın listeye gider', () => {
    expect(backToList('/cari', { state: { listSearch: '?q=vida&sayfa=2' } })).toEqual({ pathname: '/cari', search: '?q=vida&sayfa=2' });
    expect(backToList('/cari', { state: null })).toEqual({ pathname: '/cari', search: '' });
  });
});
