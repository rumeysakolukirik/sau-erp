// Transfer ekranlarının saf mantığı: hesap cümleleri ve süreç adımları.
import { formatDateTime, formatMoney, formatQty, formatUnit, ROLE_LABELS } from '../../utils/format.js';

const RESULTS = { ONAY: 'Onayladı', RED: 'Reddetti', SEVK: 'Sevk etti', TESLIM: 'Teslim aldı', ACIKLANDI: 'Açıkladı' };

export function transferSteps(transfer) {
  const first = {
    key: 'hazir', state: 'done', at: transfer.createdAt,
    name: transfer.origin === 'PROPOSAL' ? 'Öneri hesaplandı' : 'Dağıtım hazırlandı',
    text: transfer.origin === 'PROPOSAL' ? 'Sistem' : 'Merkez',
  };
  return [first, ...(transfer.steps ?? []).map((s, i) => {
    const base = { key: `${s.nodeId}-${i}`, name: s.name };
    if (!s.completedAt) {
      const deadline = s.nodeId === 'bolgeOnayi' && transfer.approvalDeadline
        ? `, son yanıt ${formatDateTime(transfer.approvalDeadline)}` : '';
      return { ...base, state: 'waiting', at: null, text: `Şu an ${ROLE_LABELS[s.role] ?? s.role} bekleniyor${deadline}` };
    }
    if (s.result === 'SURE_DOLDU') return { ...base, state: 'rejected', at: s.completedAt, text: 'Süresinde yanıt verilmedi, yöneticiye geçti' };
    if (s.result === 'IPTAL') return { ...base, state: 'rejected', at: s.completedAt, text: 'Vazgeçildi' };
    return {
      ...base, state: s.result === 'RED' ? 'rejected' : 'done', at: s.completedAt,
      text: [s.completedByName, RESULTS[s.result]].filter(Boolean).join(' · '),
    };
  })];
}

/** Önerinin hesabı iki şube için satır satır; onaylayan sayının nereden geldiğini görür. */
export function calculationRows(transfer) {
  const c = transfer.calculation;
  if (!c) return [];
  const row = (place, stock, daily, result) => ({
    place, stock, daily, sellable: Math.min(Number(daily) * c.daysLeft, Number.MAX_SAFE_INTEGER), result,
  });
  const room = Math.max(0, Number(c.toDailySales) * c.daysLeft - Number(c.toStock));
  return [
    row(transfer.from.name, c.fromStock, c.fromDailySales, `${formatQty(c.wasteBefore)} elde kalır`),
    row(transfer.to.name, c.toStock, c.toDailySales, room > 0 ? `${formatQty(room)} daha satabilir` : 'Yeri yok'),
  ];
}

export function savingText(transfer) {
  const c = transfer.calculation;
  const unit = formatUnit(transfer.lines[0].unitCode);
  return `${formatQty(transfer.lines[0].quantity)} ${unit} × ${formatMoney(c.unitCost)} ₺ maliyet = ${formatMoney(c.savedTry)} ₺ kurtarılır. `
    + `Taşıma masrafı ${formatMoney(c.transportCostTry)} ₺.`;
}
