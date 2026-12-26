/** Kaçak Radarı ekranının sözlükleri ve hesapları. */
export const CATEGORIES = {
  LOSS: { label: 'Olası kayıp', hint: 'Fiyat farkı, zararına satış, tarihi geçecek mal', icon: 'trend', tone: 'bad' },
  AT_RISK: { label: 'Risk altındaki tutar', hint: 'Henüz kaybedilmedi, işlem bekliyor', icon: 'alert', tone: 'warn' },
  TIED_UP: { label: 'Bağlı para', hint: 'Satılmayan stokta duruyor', icon: 'box', tone: '' },
};
export const FINDING_STATUSES = {
  WATCHING: 'İzleniyor', OPEN: 'Açık', IN_REVIEW: 'İnceleniyor', RESOLVED: 'Çözüldü', FALSE_ALARM: 'Yanlış alarm',
};
export const ROLE_NAMES = { MUHASEBE: 'Muhasebe', YONETICI: 'Yönetici' };

export const isClosed = (f) => f.status === 'RESOLVED' || f.status === 'FALSE_ALARM';

/** Bulgunun yaşam döngüsünü tek cümlede anlatır. */
export function closingText(f) {
  if (!isClosed(f)) return null;
  if (f.status === 'FALSE_ALARM') return `${f.closedByName} yanlış alarm saydı: ${f.falseAlarmReason}`;
  return f.closedByName ? `${f.closedByName} çözdü: ${f.closeNote}` : 'Durum ortadan kalktığı için kendiliğinden kapandı';
}
