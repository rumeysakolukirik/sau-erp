import { describe, expect, it } from 'vitest';
import { visibleTaxFields } from './invoiceLine.js';
import { calculateTotals } from './invoiceMath.js';

const line = { quantity: 1, unitPrice: 1000, vatRate: 20, withholdingCode: '602', withholdingRate: 50, exemptionCode: '301' };

describe('fatura kaleminde ekranda görünmeyen vergi alanları', () => {
  it('tip Tevkifatlı değilse tevkifat önizlemeden düşülmez', () => {
    expect(calculateTotals([visibleTaxFields(line, 'TEVKIFAT')]).payable).toBe(1100);
    expect(calculateTotals([visibleTaxFields(line, 'SATIS')]).payable).toBe(1200);
  });

  it('KDV %0 değilse eski istisna kodu gönderilmez', () => {
    expect(visibleTaxFields(line, 'SATIS').exemptionCode).toBe('');
    expect(visibleTaxFields({ ...line, vatRate: 0 }, 'SATIS').exemptionCode).toBe('301');
    expect(visibleTaxFields(line, 'ISTISNA').exemptionCode).toBe('301');
  });
});
