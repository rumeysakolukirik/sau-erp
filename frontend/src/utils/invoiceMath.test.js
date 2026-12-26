import { describe, expect, it } from 'vitest';
import { calculateTotals } from './invoiceMath.js';

describe('fatura tutar hesabı (backend InvoiceCalculatorTest ile aynı örnekler)', () => {
  it('iskonto ve KDV satır bazında', () => {
    const t = calculateTotals([
      { quantity: 2, unitPrice: 100, discountRate: 10, vatRate: 20 },
      { quantity: 3, unitPrice: 33.3333, vatRate: 10 },
    ]);
    expect(t).toMatchObject({ gross: 300, discount: 20, net: 280, vat: 46, withholding: 0, payable: 326 });
  });

  it('tevkifat ödenecekten düşer', () => {
    const t = calculateTotals([{ quantity: 1, unitPrice: 1000, vatRate: 20, withholdingRate: 50 }]);
    expect(t.withholding).toBe(100);
    expect(t.payable).toBe(1100);
  });

  it('yarım kuruş yukarı yuvarlanır', () => {
    const t = calculateTotals([{ quantity: 1, unitPrice: 0.125, vatRate: 20 }]);
    expect(t.net).toBe(0.13);
    expect(t.vat).toBe(0.03);
    expect(t.payable).toBe(0.16);
  });

  it('tam yarım kuruş, bilgisayarda biraz eksik tutulsa da sunucudaki gibi yukarı yuvarlanır', () => {
    // 21,35 × %10 = 2,135; bilgisayarda 2,13499… çıktığı için önizleme 1 kuruş eksik gösteriyordu
    expect(calculateTotals([{ quantity: 1, unitPrice: 21.35, vatRate: 10 }]).vat).toBe(2.14);
    expect(calculateTotals([{ quantity: 21.5, unitPrice: 911.63, vatRate: 0 }]).net).toBe(19600.05);
    expect(calculateTotals([{ quantity: 5, unitPrice: '2048.549', vatRate: 0 }]).net).toBe(10242.75);
    expect(calculateTotals([{ quantity: 1, unitPrice: 1234.5649, vatRate: 0 }]).net).toBe(1234.56);
  });
});
