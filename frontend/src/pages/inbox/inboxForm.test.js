import { describe, expect, it } from 'vitest';
import { daysLeftText, manualLineBody } from './inboxForm.js';

describe('elle girilen gelen fatura kalemi', () => {
  const line = { description: 'Süt', sellerItemCode: '', quantity: '3', unitPrice: '12.5', vatRate: 1 };

  it('boş bırakılan birim fiyat ve miktar 0 olarak gönderilmez', () => {
    expect(manualLineBody({ ...line, unitPrice: '', quantity: '' })).toMatchObject({ unitPrice: null, quantity: null });
  });

  it('yazılan değerler sayı olarak gider, bilerek yazılan 0 korunur', () => {
    expect(manualLineBody(line)).toEqual({ description: 'Süt', sellerItemCode: null, quantity: 3, unitPrice: 12.5, vatRate: 1 });
    expect(manualLineBody({ ...line, unitPrice: '0' }).unitPrice).toBe(0);
  });
});

describe('yanıt süresi yazısı', () => {
  it('karara bağlanan belgede API gün göndermez, yazı boş kalır', () => {
    expect(daysLeftText(undefined)).toBe('');
    expect(daysLeftText(null)).toBe('');
  });

  it('açık belgede kalan günü yazar', () => {
    expect(daysLeftText(3)).toBe(' (3 gün kaldı)');
    expect(daysLeftText(0)).toBe(' (0 gün kaldı)');
    expect(daysLeftText(-1)).toBe(' (doldu)');
  });
});
