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
