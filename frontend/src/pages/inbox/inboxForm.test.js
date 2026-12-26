import { describe, expect, it } from 'vitest';
import { daysLeftText, manualLineBody, responseState } from './inboxForm.js';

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

describe('kabul/ret yanıtının durumu', () => {
  it('yanıt gerekmeyen belgede satır çıkmaz', () => {
    expect(responseState({})).toBeNull();
  });

  it('iletilen yanıtta uyarı metni yoktur', () => {
    const s = responseState({ response: { status: 'SENT', accepted: true, sentAt: '2027-01-02T10:00:00Z' } });
    expect(s).toMatchObject({ label: 'Kabul yanıtı', text: 'İletildi', tone: 'good' });
    expect(s.detail).toBeUndefined();
  });

  it('iletilemeyen yanıtta nedeni ve kararın kayıtlı olduğunu yazar', () => {
    const s = responseState({ response: { status: 'FAILED', accepted: false, message: 'Şifre yanlış' } });
    expect(s).toMatchObject({ label: 'Ret yanıtı', text: 'İletilemedi', tone: 'bad' });
    expect(s.detail).toContain('Kararınız kayıtlı');
    expect(s.detail).toContain('Şifre yanlış');
  });

  it('bekleyen yanıtın yeniden deneneceğini yazar', () => {
    expect(responseState({ response: { status: 'PENDING', accepted: true, message: 'Bağlanılamadı' } }).detail)
      .toContain('kendiliğinden yeniden deneyecek');
  });

  it('kuyruktan önceki belgede eski gönderim tarihi görünür', () => {
    expect(responseState({ responseSentAt: '2026-12-01T10:00:00Z' })).toMatchObject({ text: 'İletildi' });
  });
});
