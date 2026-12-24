import { describe, expect, it } from 'vitest';
import { calculationRows, savingText, transferSteps } from './transferView.js';

const yogurt = {
  origin: 'PROPOSAL', createdAt: '2027-01-04T06:00:00Z', approvalDeadline: '2027-01-05T06:00:00Z',
  from: { name: 'A' }, to: { name: 'B' },
  lines: [{ quantity: 70, unitCode: 'KOLI' }],
  calculation: { daysLeft: 9, fromStock: 120, fromDailySales: 5, toStock: 20, toDailySales: 10, wasteBefore: 75, wasteAfter: 5,
    unitCost: 150, transportCostTry: 500, savedTry: 10500 },
  steps: [{ nodeId: 'bolgeOnayi', name: 'Bölge müdürü onayı', role: 'BOLGE_MUDURU', enteredAt: '2027-01-04T06:00:00Z' }],
};

describe('transfer görünümü', () => {
  it('iş analizi örneğinin hesabını iki satırda gösterir', () => {
    const [a, b] = calculationRows(yogurt);
    expect(a).toMatchObject({ place: 'A', sellable: 45, result: '75 elde kalır' });
    expect(b).toMatchObject({ place: 'B', sellable: 90, result: '70 daha satabilir' });
    expect(savingText(yogurt)).toContain('10.500,00 ₺ kurtarılır');
  });

  it('bekleyen adımda kimin ve ne zamana kadar beklendiği yazar', () => {
    const steps = transferSteps(yogurt);
    expect(steps.map((s) => s.state)).toEqual(['done', 'waiting']);
    expect(steps[1].text).toContain('Bölge müdürü bekleniyor, son yanıt');
  });

  it('süresi dolan onay yöneticiye geçmiş görünür', () => {
    const steps = transferSteps({ ...yogurt, steps: [{ ...yogurt.steps[0], completedAt: '2027-01-05T06:00:00Z', result: 'SURE_DOLDU' }] });
    expect(steps[1]).toMatchObject({ state: 'rejected', text: 'Süresinde yanıt verilmedi, yöneticiye geçti' });
  });

  it('elle hazırlanan dağıtımda hesap satırı yoktur', () => {
    expect(calculationRows({ calculation: undefined })).toEqual([]);
  });
});
