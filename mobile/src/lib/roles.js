// Rol kuralları web ile aynı (İş Analiz §3.2). Ekranlar ve butonlar buna göre gösterilir; asıl kontrol backend'de.

export const has = (user, role) => Boolean(user?.roles?.includes(role));

export const can = {
  seeInvoices: (u) => has(u, 'MUHASEBE') || has(u, 'SATIS') || has(u, 'YONETICI'),
  // Şubede çalışan depo kullanıcısına sunucu 403 döner: gelen faturalar merkezin işidir
  seeInbox: (u) => has(u, 'MUHASEBE') || has(u, 'YONETICI') || (has(u, 'DEPO') && u.warehouseId == null),
  decideInbox: (u, doc) => (doc?.status === 'PENDING_APPROVAL' ? has(u, 'YONETICI') : has(u, 'MUHASEBE') || has(u, 'YONETICI')),
  collect: (u) => has(u, 'MUHASEBE'),
};
