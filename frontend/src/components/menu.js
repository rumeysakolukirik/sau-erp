/**
 * Sol menü: modüllere göre gruplu (ERP alışkanlığı: satış → satın alma → cari → stok → finans → rapor → sistem).
 * roles verilmeyen öğeyi tüm roller görür; grubun hiçbir öğesi görünmüyorsa grup başlığı da gizlenir.
 */
export const MENU = [
  {
    items: [
      { to: '/', label: 'Ana Sayfa', icon: 'home', end: true },
      { to: '/radar', label: 'Kaçak Radarı', icon: 'radar', roles: ['MUHASEBE', 'YONETICI'] },
    ],
  },
  {
    title: 'Satış',
    items: [
      { to: '/faturalar', label: 'Satış Faturaları', icon: 'invoice', roles: ['MUHASEBE', 'SATIS', 'YONETICI'] },
      { to: '/irsaliyeler', label: 'İrsaliyeler', icon: 'truck', roles: ['MUHASEBE', 'YONETICI', 'SATIS', 'DEPO'] },
    ],
  },
  {
    title: 'Satın Alma',
    items: [{ to: '/gelen-kutusu', label: 'Gelen Faturalar', icon: 'inbox', roles: ['MUHASEBE', 'YONETICI', 'DEPO'], centralOnly: true }],
  },
  {
    title: 'Cari',
    items: [
      { to: '/cari', label: 'Cari Hesaplar', icon: 'users', roles: ['MUHASEBE', 'YONETICI', 'SATIS', 'DEPO'] },
      { to: '/finans/yaslandirma', label: 'Yaşlandırma', icon: 'clock', roles: ['MUHASEBE', 'YONETICI'] },
    ],
  },
  {
    title: 'Stok',
    items: [
      { to: '/stok/urunler', label: 'Ürünler', icon: 'box' },
      { to: '/stok/durum', label: 'Stok Durumu', icon: 'chart' },
      { to: '/stok/partiler', label: 'Partiler ve SKT', icon: 'calendar' },
      { to: '/stok/transferler', label: 'Transferler', icon: 'truck', roles: ['MUHASEBE', 'YONETICI', 'DEPO', 'BOLGE_MUDURU'] },
      { to: '/stok/gun-sonu', label: 'Gün Sonu Satışı', icon: 'upload', roles: ['MUHASEBE', 'YONETICI', 'DEPO', 'BOLGE_MUDURU'] },
      { to: '/stok/islemler', label: 'Stok İşlemleri', icon: 'repeat', roles: ['DEPO'] },
      { to: '/stok/depolar', label: 'Depolar ve Şubeler', icon: 'warehouse' },
    ],
  },
  {
    title: 'Finans',
    items: [
      { to: '/finans/fisler', label: 'Tahsilat / Ödeme', icon: 'wallet', roles: ['MUHASEBE', 'YONETICI', 'SATIS'] },
      { to: '/finans/hesaplar', label: 'Kasa ve Banka', icon: 'bank', roles: ['MUHASEBE', 'YONETICI'] },
      { to: '/finans/cekler', label: 'Çek ve Senet', icon: 'cheque', roles: ['MUHASEBE', 'YONETICI'] },
    ],
  },
  {
    title: 'Raporlar',
    items: [{ to: '/raporlar', label: 'Raporlar', icon: 'report', roles: ['MUHASEBE', 'YONETICI', 'SATIS'] }],
  },
  {
    title: 'Sistem',
    items: [
      { to: '/veri-gecisi', label: 'Veri Geçişi', icon: 'upload', roles: ['MUHASEBE', 'YONETICI'] },
      { to: '/e-postalar', label: 'E-postalar', icon: 'mail', roles: ['MUHASEBE', 'YONETICI'] },
      { to: '/parametreler', label: 'Parametre Merkezi', icon: 'sliders', roles: ['MUHASEBE', 'YONETICI'] },
      { to: '/bildirimler', label: 'Bildirim Ayarlarım', icon: 'bell' },
      { to: '/tanimlar', label: 'Tanımlar', icon: 'settings', roles: ['MUHASEBE', 'YONETICI', 'SATIS', 'DEPO'] },
    ],
  },
];

/** Rolüne göre görünür menü (boş gruplar çıkarılmış). Şubeye atanan çalışan merkezin işlerini görmez. */
export function visibleMenu(hasRole, atBranch = false) {
  return MENU.map((g) => ({ ...g, items: g.items.filter((m) => !(atBranch && m.centralOnly)).filter((m) => !m.roles || m.roles.some(hasRole)) }))
    .filter((g) => g.items.length > 0);
}

/** Bulunulan sayfa için yol: ["Finans", "Kasa ve Banka"]. En uzun eşleşen menü yolu seçilir. */
export function breadcrumb(pathname) {
  let best = null;
  for (const g of MENU) {
    for (const m of g.items) {
      const match = m.end ? pathname === m.to : pathname === m.to || pathname.startsWith(`${m.to}/`);
      if (match && (!best || m.to.length > best.item.to.length)) best = { group: g.title, item: m };
    }
  }
  if (!best || best.item.to === '/') return [];
  return [best.group, best.item.label].filter(Boolean).filter((v, i, a) => a.indexOf(v) === i);
}
