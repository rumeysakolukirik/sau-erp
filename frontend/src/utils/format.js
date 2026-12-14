const money = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const formatMoney = (value) => (value === null || value === undefined ? '—' : money.format(Number(value)));

export const formatDate = (iso) => (iso ? new Date(`${iso}T00:00:00`).toLocaleDateString('tr-TR') : '—');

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
  REVERSAL: 'Ters kayıt',
};

const qty = new Intl.NumberFormat('tr-TR', { maximumFractionDigits: 4 });
export const formatQty = (value) => (value === null || value === undefined ? '—' : qty.format(Number(value)));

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
};
export const DESPATCH_DIRECTIONS = { OUT: 'Satış (çıkış)', IN: 'Alış (giriş)' };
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
