import { describe, expect, it } from 'vitest';
import { reconciliation } from './reconciliation.js';

describe('veri geçişi mutabakatı', () => {
  it('denemede veritabanı toplamı gelmez, satır gösterilmez', () => {
    expect(reconciliation({ sourceControlTotal: 4 })).toEqual({ written: false, matched: false });
    expect(reconciliation({ sourceControlTotal: 4, targetControlTotal: null }).written).toBe(false);
  });

  it('aktarımda iki toplam karşılaştırılır, sıfır da bir toplamdır', () => {
    expect(reconciliation({ sourceControlTotal: 1300.5, targetControlTotal: 1300.5 })).toEqual({ written: true, matched: true });
    expect(reconciliation({ sourceControlTotal: 0, targetControlTotal: 0 })).toEqual({ written: true, matched: true });
    expect(reconciliation({ sourceControlTotal: 5, targetControlTotal: 4 })).toEqual({ written: true, matched: false });
  });
});
