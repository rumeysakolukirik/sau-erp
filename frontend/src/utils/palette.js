// Komut paletinin (Ctrl+K) arama kuralları; ekrandan bağımsız, birim testli.

const PLAIN = { ı: 'i', ş: 's', ğ: 'g', ü: 'u', ö: 'o', ç: 'c', â: 'a', î: 'i' };

/** Küçük harfe çevirir ve Türkçe harfleri sadeleştirir: "Kaçak" da "kacak" da aynı sonucu bulur. */
export const plain = (text) => text.toLocaleLowerCase('tr-TR').replace(/[ışğüöçâî]/g, (c) => PLAIN[c]);

/** Sık açılan formlar; roller, liste sayfalarındaki "+ Yeni" düğmeleriyle aynıdır. */
const FORMS = [
  { to: '/faturalar/yeni', label: 'Yeni satış faturası', icon: 'invoice', roles: ['SATIS', 'MUHASEBE'] },
  { to: '/cari/yeni', label: 'Yeni cari', icon: 'users', roles: ['YONETICI', 'MUHASEBE', 'SATIS'] },
  { to: '/stok/urunler/yeni', label: 'Yeni ürün', icon: 'box', roles: ['DEPO', 'YONETICI'] },
  { to: '/irsaliyeler/yeni', label: 'Yeni irsaliye', icon: 'truck', roles: ['DEPO', 'SATIS'] },
];

/** Kullanıcının menüsündeki ekranlar ve açabildiği formlar; yazılan her kelime geçmelidir. */
export function findScreens(groups, hasRole, text) {
  const words = plain(text).split(/\s+/).filter(Boolean);
  return [
    ...groups.flatMap((g) => g.items.map((m) => ({ ...m, hint: g.title ?? 'Genel' }))),
    ...FORMS.filter((f) => f.roles.some(hasRole)).map((f) => ({ ...f, hint: 'Yeni kayıt' })),
  ]
    .filter((s) => words.every((w) => plain(`${s.label} ${s.hint}`).includes(w)))
    .map(({ to, label, icon, hint }) => ({ key: to, to, label, icon, hint }));
}

/** Kayıt araması en az iki harfle başlar; menüsünde o liste olmayan kullanıcı için istek atılmaz. */
export function recordSources(groups, text) {
  if (text.trim().length < 2) return [];
  const menu = new Set(groups.flatMap((g) => g.items.map((m) => m.to)));
  return ['/cari', '/stok/urunler', '/faturalar'].filter((to) => menu.has(to));
}
