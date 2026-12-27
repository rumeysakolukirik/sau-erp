import { describe, expect, it } from 'vitest';
import { can } from './roles.js';

describe('gelen fatura yetkisi', () => {
  it('şubede çalışan depo kullanıcısı gelen faturaları görmez (sunucu 403 döner)', () => {
    expect(can.seeInbox({ roles: ['DEPO'], warehouseId: 7 })).toBe(false);
  });
  it('merkez depo, muhasebe ve yönetici görür', () => {
    expect(can.seeInbox({ roles: ['DEPO'] })).toBe(true);
    expect(can.seeInbox({ roles: ['DEPO'], warehouseId: null })).toBe(true);
    expect(can.seeInbox({ roles: ['MUHASEBE'], warehouseId: 7 })).toBe(true);
    expect(can.seeInbox({ roles: ['YONETICI'] })).toBe(true);
    expect(can.seeInbox({ roles: ['SATIS'] })).toBe(false);
  });
});
