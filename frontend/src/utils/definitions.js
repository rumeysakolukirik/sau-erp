// Tanımlar ekranının kuralları (TAN-01, TAN-02, TAN-03). Son denetim her zaman backend'dedir.
import { isValidVkn } from './taxId.js';

export const COMPANY_FIELDS = [
  { key: 'title', label: 'Unvan', required: true, max: 250, wide: true },
  { key: 'taxId', label: 'VKN', required: true, max: 10 },
  { key: 'taxOffice', label: 'Vergi dairesi', required: true, max: 100 },
  { key: 'address', label: 'Adres', required: true, max: 500, wide: true },
  { key: 'district', label: 'İlçe', max: 100 },
  { key: 'city', label: 'İl', required: true, max: 100 },
  { key: 'phone', label: 'Telefon', max: 30 },
  { key: 'email', label: 'E-posta', max: 200 },
  { key: 'webSite', label: 'Web sitesi', max: 200 },
  { key: 'eInvoiceAlias', label: 'e-Fatura etiketi', max: 200 },
  { key: 'tradeRegistryNo', label: 'Ticaret sicil no', max: 50 },
  { key: 'mersisNo', label: 'MERSİS no', max: 16 },
];

/** API'den gelmeyen (boş) alanlar formda '' olur. */
export const companyForm = (company) => Object.fromEntries(COMPANY_FIELDS.map(({ key }) => [key, company?.[key] ?? '']));

export function companyErrors(form) {
  const errors = {};
  COMPANY_FIELDS.filter((f) => f.required && !form[f.key].trim()).forEach((f) => {
    errors[f.key] = `${f.label} zorunludur`;
  });
  if (!errors.taxId && !isValidVkn(form.taxId.trim())) errors.taxId = 'Geçerli bir VKN giriniz (10 hane)';
  if (form.mersisNo.trim() && !/^\d{16}$/.test(form.mersisNo.trim())) errors.mersisNo = 'MERSİS no 16 hane olmalıdır';
  return errors;
}

/** İstek gövdesi: id, formun açıldığı sürümdür; bu arada başkası değiştirdiyse backend 409 döner. */
export const companyBody = (form, id) => ({
  id,
  ...Object.fromEntries(Object.entries(form).map(([k, v]) => [k, v.trim() || null])),
});

/** Seçim listesi: aktif tanımlar ve kayıtta zaten duran pasif tanım. */
export const selectable = (items, isCurrent) => (items ?? []).filter((x) => x.active || isCurrent(x));

export const passiveSuffix = (item) => (item.active ? '' : ' (pasif)');

/** Pasife almadan önce gösterilen uyarı; kind: 'unit' | 'vat'. */
export function deactivateWarning(kind, usage) {
  const effects = [];
  if (usage.activeProductCount > 0) {
    effects.push(kind === 'vat'
      ? `Bu oranı ${usage.activeProductCount} aktif ürün kullanıyor. Kartlarında yeni oran seçilmeden bu ürünler varsayılan oranla faturalanamaz.`
      : `Bu birimi ${usage.activeProductCount} aktif ürün kullanıyor. Onlar bu birimle çalışmaya devam eder.`);
  }
  if (usage.draftInvoiceCount > 0) {
    effects.push(`${usage.draftInvoiceCount} taslak faturada geçiyor. Taslaklar olduğu gibi onaylanabilir; düzenlenirse yeni ${kind === 'vat' ? 'oran' : 'birim'} seçilmesi gerekebilir.`);
  }
  effects.push('Kesilmiş faturalar etkilenmez.');
  return effects.join(' ');
}
