import { describe, expect, it } from 'vitest';
import { companyBody, companyErrors, companyForm, deactivateWarning, selectable } from './definitions.js';

const company = { id: 3, title: 'Demo A.Ş.', taxId: '1111111114', taxOffice: 'Sakarya', address: 'Esentepe', city: 'Sakarya' };

describe('şirket formu', () => {
  it('API’nin göndermediği boş alanlar forma boş metin olarak gelir', () => {
    expect(companyForm(company)).toMatchObject({ title: 'Demo A.Ş.', phone: '', mersisNo: '' });
    expect(companyForm(undefined).title).toBe('');
  });

  it('geçerli bilgi hatasızdır', () => {
    expect(companyErrors(companyForm(company))).toEqual({});
  });

  it('zorunlu alan, VKN ve MERSİS no denetlenir', () => {
    const errors = companyErrors({ ...companyForm(company), title: '  ', taxId: '1111111115', mersisNo: '12' });
    expect(Object.keys(errors).sort()).toEqual(['mersisNo', 'taxId', 'title']);
    expect(companyErrors({ ...companyForm(company), taxId: '' }).taxId).toBe('VKN zorunludur');
  });

  it('istek, formun açıldığı sürümü taşır; boşluklar atılır, boş alan null olur', () => {
    const body = companyBody({ ...companyForm(company), title: ' Yeni A.Ş. ' }, 3);
    expect(body).toMatchObject({ id: 3, title: 'Yeni A.Ş.', phone: null });
  });
});

describe('seçim listesi', () => {
  const rates = [{ id: 1, rate: 18, active: false }, { id: 2, rate: 20, active: true }, { id: 3, rate: 8, active: false }];

  it('yeni kayıtta yalnızca aktif olanlar görünür', () => {
    expect(selectable(rates, () => false).map((r) => r.id)).toEqual([2]);
    expect(selectable(undefined, () => false)).toEqual([]);
  });

  it('kayıtta duran pasif oran listede kalır, yoksa kutu yanlış oranı gösterir', () => {
    expect(selectable(rates, (r) => r.rate === 18).map((r) => r.id)).toEqual([1, 2]);
  });
});

describe('pasife alma uyarısı', () => {
  it('etkilenen ürün ve taslak sayısını söyler', () => {
    const text = deactivateWarning('vat', { activeProductCount: 12, draftInvoiceCount: 2 });
    expect(text).toContain('12 aktif ürün');
    expect(text).toContain('2 taslak');
    expect(text).toContain('Kesilmiş faturalar etkilenmez');
  });

  it('kullanılmayan tanımda sayı yazmaz', () => {
    expect(deactivateWarning('unit', { activeProductCount: 0, draftInvoiceCount: 0 })).toBe('Kesilmiş faturalar etkilenmez.');
  });
});
