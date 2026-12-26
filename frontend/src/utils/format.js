const money = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const formatMoney = (value) => (value === null || value === undefined ? '—' : money.format(Number(value)));

const CURRENCY_SIGNS = { TRY: '₺', USD: '$', EUR: '€', GBP: '£' };
/** Tutarı para birimi işaretiyle yazar: 72.720,00 ₺ */
export const formatAmount = (value, currency = 'TRY') =>
  (value === null || value === undefined ? '—' : `${formatMoney(value)} ${CURRENCY_SIGNS[currency] ?? currency}`);

export const formatDate = (iso) => (iso ? new Date(`${iso}T00:00:00`).toLocaleDateString('tr-TR') : '—');
export const formatDateTime = (iso) => (iso ? new Date(iso).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' }) : '—');

export const ROLE_LABELS = { YONETICI: 'Yönetici', MUHASEBE: 'Muhasebe', SATIS: 'Satış', DEPO: 'Depo', BOLGE_MUDURU: 'Bölge müdürü' };
export const PARTY_ROLES = { CUSTOMER: 'Müşteri', SUPPLIER: 'Tedarikçi', BOTH: 'Müşteri + Tedarikçi' };
export const LEGAL_TYPES = { CORPORATE: 'Tüzel kişi', INDIVIDUAL: 'Gerçek kişi' };
export const TXN_SOURCES = {
  SALES_INVOICE: 'Satış faturası',
  PURCHASE_INVOICE: 'Alış faturası',
  SALES_RETURN: 'Satış iadesi',
  PURCHASE_RETURN: 'Alış iadesi',
  COLLECTION: 'Tahsilat',
  PAYMENT: 'Ödeme',
  CHEQUE: 'Çek/Senet',
  OPENING: 'Açılış',
  ADJUSTMENT: 'Düzeltme',
  EXCHANGE_DIFFERENCE: 'Kur farkı',
  REVERSAL: 'Ters kayıt',
};

const qty = new Intl.NumberFormat('tr-TR', { maximumFractionDigits: 4 });
export const formatQty = (value) => (value === null || value === undefined ? '—' : qty.format(Number(value)));

// Ürün kartındaki birim kodu ve e-Fatura'daki uluslararası karşılığı aynı adla gösterilir
const UNIT_NAMES = {
  ADET: 'adet', C62: 'adet', KG: 'kg', KGM: 'kg', LT: 'litre', LTR: 'litre', M: 'm', MTR: 'm', M2: 'm²', MTK: 'm²',
  SAAT: 'saat', HUR: 'saat', KOLI: 'koli', CT: 'koli',
};
export const formatUnit = (code) => UNIT_NAMES[code] ?? code ?? '';

export const PRODUCT_TYPES = { GOODS: 'Mal', SERVICE: 'Hizmet' };
export const MOVEMENT_TYPES = {
  PURCHASE: 'Alış',
  SALE: 'Satış',
  SALES_RETURN: 'Satış iadesi',
  PURCHASE_RETURN: 'Alış iadesi',
  TRANSFER_IN: 'Transfer giriş',
  TRANSFER_OUT: 'Transfer çıkış',
  COUNT_ADJ: 'Sayım farkı',
  OPENING: 'Açılış',
  REVERSAL: 'Ters kayıt (iptal)',
  WASTE: 'Fire (imha)',
};
export const WAREHOUSE_KINDS = { CENTRAL: 'Merkez deposu', BRANCH: 'Şube' };
export const EXPIRY_KINDS = { STT: 'Son tüketim tarihi (STT)', TETT: 'Tavsiye edilen tüketim tarihi (TETT)' };
/** Parti durumu: [yazı, rozet sınıfı]. Renk tek başına anlam taşımaz, yanında hep yazı vardır. */
export const LOT_STATUSES = {
  OK: ['Uygun', 'good'],
  NEAR: ['Tarihi yaklaşıyor', 'warn'],
  SEPARATED: ['Ayrıldı, karar bekliyor', 'warn'],
  ALLOWED: ['Yönetici izniyle satılıyor', ''],
  EXPIRED: ['Tarihi geçti, satılamaz', 'bad'],
};
export const TRANSFER_STATUSES = {
  PROPOSED: ['Onay bekliyor', 'warn'],
  APPROVED: ['Sevk edilecek', 'warn'],
  SHIPPED: ['Yolda', 'warn'],
  RECEIVED: ['Teslim alındı', 'good'],
  REJECTED: ['Reddedildi', ''],
  CANCELLED: ['Vazgeçildi', ''],
};
export const DIFFERENCE_KINDS = { WASTE: 'Fire (yolda bozuldu)', COUNT: 'Sayım hatası', RETURN: 'Gönderene geri döndü' };
export const DESPATCH_DIRECTIONS = { OUT: 'Satış (çıkış)', IN: 'Alış (giriş)' };
export const DESPATCH_PURPOSES = { SALE: 'Satış', SAMPLE: 'Numune', CONSIGNMENT: 'Konsinye' };
export const DESPATCH_STATUSES = { DRAFT: 'Taslak', APPROVED: 'Onaylı', INVOICED: 'Faturalandı', CANCELLED: 'İptal' };

/** API hata detaylarını { alan: mesaj } nesnesine çevirir. */
export const fieldErrors = (err) => Object.fromEntries((err?.details ?? []).map((d) => [d.field, d.message]));

export const INVOICE_STATUSES = {
  DRAFT: 'Taslak',
  APPROVED: 'Onaylandı',
  SENT: 'Gönderildi',
  DELIVERED: 'Alıcıya ulaştı',
  ACCEPTED: 'Kabul edildi',
  REJECTED: 'Reddedildi',
  CANCELLED: 'İptal',
  ERROR: 'Gönderim hatası',
  REGISTERED: 'Kayıtlı',
};
export const INVOICE_TYPES = { SATIS: 'Satış', IADE: 'İade', TEVKIFAT: 'Tevkifatlı', ISTISNA: 'İstisna', OZELMATRAH: 'Özel matrah' };
export const DOCUMENT_KINDS = { E_INVOICE: 'e-Fatura', E_ARCHIVE: 'e-Arşiv', PAPER: 'Kâğıt' };
export const PROFILES = { TEMELFATURA: 'Temel', TICARIFATURA: 'Ticari', EARSIVFATURA: 'e-Arşiv' };

export const INBOX_STATUSES = {
  NEW: 'Yeni',
  IN_REVIEW: 'İncelemede',
  PENDING_APPROVAL: 'Yönetici onayında',
  ACCEPTED: 'Kabul edildi',
  REJECTED: 'Reddedildi',
  REGISTERED: 'Kayda alındı',
};
export const MAIL_FILE_STATUSES = {
  IMPORTED: 'Kutuya alındı',
  WAITING: 'Bilgi bekliyor',
  QUARANTINED: 'Gönderen onayı bekliyor',
  DUPLICATE: 'Daha önce geldi',
  REJECTED: 'Alınmadı',
  DISMISSED: 'Fatura değil',
};
export const INBOX_SOURCES = { E_INVOICE: 'e-Fatura', EMAIL: 'E-posta', PAPER: 'Kâğıt' };
export const CHECK_NAMES = {
  PARTY_MATCH: 'Cari eşleşmesi',
  DUPLICATE: 'Mükerrer kontrolü',
  TOTALS: 'Toplamlar',
  VAT_CALC: 'KDV hesabı',
  DESPATCH_MATCH: 'İrsaliye eşleşmesi',
  PRODUCT_MATCH: 'Ürün eşleşmesi',
  DEADLINE: 'Yanıt süresi',
};

export const PAYMENT_DIRECTIONS = { COLLECTION: 'Tahsilat', PAYMENT: 'Ödeme' };
export const PAYMENT_METHODS = {
  CASH: 'Nakit',
  BANK_TRANSFER: 'Havale/EFT',
  CREDIT_CARD: 'Kredi kartı',
  CHEQUE: 'Çek',
  PROMISSORY_NOTE: 'Senet',
};
export const ACCOUNT_TYPES = { CASH: 'Kasa', BANK: 'Banka' };
export const TREASURY_TYPES = {
  COLLECTION: 'Tahsilat',
  PAYMENT: 'Ödeme',
  TRANSFER_IN: 'Virman giriş',
  TRANSFER_OUT: 'Virman çıkış',
  CHEQUE_COLLECT: 'Çek tahsili',
  CHEQUE_PAY: 'Çek ödemesi',
  EXPENSE: 'Masraf',
  INCOME: 'Gelir',
  OPENING: 'Açılış',
  REVERSAL: 'Ters kayıt',
};
export const CHEQUE_STATUSES = {
  PORTFOLIO: 'Portföyde',
  ENDORSED: 'Ciro edildi',
  IN_BANK: 'Bankada (tahsilde)',
  COLLECTED: 'Tahsil edildi',
  ISSUED: 'Verildi',
  PAID: 'Ödendi',
  BOUNCED: 'Karşılıksız',
  RETURNED: 'İade',
};

export const EMAIL_KINDS = {
  APPROVAL_REQUEST: 'Onay isteği',
  APPROVAL_RESULT: 'Onay sonucu',
  DEADLINE: 'Yanıt süresi uyarısı',
  DAILY_SUMMARY: 'Günlük özet',
  INVOICE: 'Fatura',
  STATEMENT: 'Cari ekstre',
  DUE_REMINDER: 'Vade hatırlatma',
  TEST: 'Deneme',
};
export const EMAIL_STATUSES = {
  DRAFT: 'Onay bekliyor',
  PENDING: 'Sırada',
  SENDING: 'Gönderiliyor',
  SENT: 'Gönderildi',
  FAILED: 'Gönderilemedi',
  CANCELLED: 'İptal',
};
export const OBJECTION_METHODS = { KEP: 'KEP', NOTER: 'Noter', TAAHHUTLU_MEKTUP: 'Taahhütlü mektup' };

/** Parametre değerini okunur yazar: true → Açık, 50000 → 50.000, "-3,1" → "3 gün önce, 1 gün sonra". */
export function formatParameter(type, value) {
  if (value === null || value === undefined || value === '') return '—';
  if (type === 'BOOLEAN') return value === 'true' ? 'Açık' : 'Kapalı';
  if (type === 'INTEGER' || type === 'DECIMAL') return qty.format(Number(value));
  if (type === 'DAY_LIST') {
    return value.split(',').map(Number)
      .map((d) => (d === 0 ? 'vade günü' : d < 0 ? `${-d} gün önce` : `${d} gün sonra`)).join(', ');
  }
  return PROFILES[value] ?? value;
}
