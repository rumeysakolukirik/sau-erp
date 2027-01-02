import { describe, expect, it } from 'vitest';
import { convertedPrice, invoiceReducer, isDirty, newInvoice } from './invoiceForm.js';

const run = (state, ...actions) => actions.reduce(invoiceReducer, state);
const kagit = { id: 7, name: 'Kağıt', unitId: 1, salesPrice: 129.9, vatRate: '10' };
const invoice = {
  partyId: 3, partyCode: 'M-1', partyName: 'Müşteri', invoiceType: 'SATIS', profile: 'EARSIVFATURA', issueDate: '2026-12-26',
  currencyCode: 'TRY', exchangeRate: 1, version: 2,
  lines: [{ productId: 7, productCode: 'U-1', description: 'Kağıt', unitCode: 'ADET', quantity: 5, unitId: 1, unitPrice: 10, discountRate: 0, vatRate: 20 }],
};

describe('invoiceReducer', () => {
  it('ürün seçilince fiyat, birim ve KDV karttan gelir', () => {
    const { lines } = run(newInvoice('2026-12-26'), { type: 'product', index: 0, product: kagit });
    expect(lines[0]).toMatchObject({ product: kagit, description: 'Kağıt', unitId: 1, unitPrice: 129.9, vatRate: 10, quantity: 1 });
  });

  it('kalem ekleme ve silme öteki kalemlere dokunmaz', () => {
    const { lines } = run(newInvoice('2026-12-26'), { type: 'addLine' }, { type: 'line', index: 1, patch: { quantity: '4' } }, { type: 'removeLine', index: 0 });
    expect(lines).toHaveLength(1);
    expect(lines[0].quantity).toBe('4');
  });

  it('para birimi değişince eski birimin kuru silinir', () => {
    const { form } = run(newInvoice('2026-12-26'), { type: 'field', name: 'currencyCode', value: 'USD' },
      { type: 'field', name: 'exchangeRate', value: '42.10' }, { type: 'field', name: 'currencyCode', value: 'EUR' });
    expect(form).toMatchObject({ currencyCode: 'EUR', exchangeRate: '' });
  });

  it('karttaki fiyat başka para birimindeyse kutuya yazılmaz', () => {
    const usd = { ...kagit, salesPrice: 100, currencyCode: 'USD' };
    const picked = run(newInvoice('2026-12-26'), { type: 'product', index: 0, product: usd });
    expect(picked.lines[0].unitPrice).toBe('');
    expect(convertedPrice(picked.lines[0], 'TRY')).toEqual({ amount: 100, currencyCode: 'USD' });

    const inUsd = run(picked, { type: 'field', name: 'currencyCode', value: 'USD' });
    expect(inUsd.lines[0].unitPrice).toBe(100);
    expect(convertedPrice(inUsd.lines[0], 'USD')).toBeNull();
    expect(run(inUsd, { type: 'field', name: 'currencyCode', value: 'TRY' }).lines[0].unitPrice).toBe('');
  });

  it('para birimi değişince elle yazılan ve kayıttan gelen fiyat korunur', () => {
    const tl = { ...kagit, currencyCode: 'TRY' };
    const toUsd = { type: 'field', name: 'currencyCode', value: 'USD' };
    const typed = run(newInvoice('2026-12-26'), { type: 'product', index: 0, product: tl },
      { type: 'line', index: 0, patch: { unitPrice: '3.10' } }, toUsd);
    expect(typed.lines[0].unitPrice).toBe('3.10');
    expect(run(newInvoice('2026-12-26'), { type: 'load', invoice }, toUsd).lines[0].unitPrice).toBe(10);
  });

  it('bilinmeyen işlem sessizce geçilmez', () => {
    expect(() => invoiceReducer(newInvoice('2026-12-26'), { type: 'yok' })).toThrow('Bilinmeyen işlem');
  });
});

describe('isDirty', () => {
  it('yeni açılan ve yüklenen fatura değişmemiş sayılır', () => {
    const fresh = newInvoice('2026-12-26');
    expect(isDirty(fresh)).toBe(false);
    expect(isDirty(run(fresh, { type: 'load', invoice }))).toBe(false);
    expect(isDirty(run(fresh, { type: 'refocus' }))).toBe(false);
  });

  it('değişiklik görülür, eski değere dönünce kalkar', () => {
    const loaded = run(newInvoice('2026-12-26'), { type: 'load', invoice });
    const changed = run(loaded, { type: 'line', index: 0, patch: { quantity: '6' } });
    expect(isDirty(changed)).toBe(true);
    expect(isDirty(run(changed, { type: 'line', index: 0, patch: { quantity: '5' } }))).toBe(false);
    expect(isDirty(run(loaded, { type: 'field', name: 'notes', value: 'acil' }))).toBe(true);
  });
});
