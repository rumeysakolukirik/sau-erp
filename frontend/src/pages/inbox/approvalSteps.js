// Onay adımlarının (AKS-03) ekrana hazırlanması; saf mantık.
import { ROLE_LABELS } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';

const RESULTS = { KABUL: 'Kabul etti', RED: 'Reddetti', AKTARILDI: 'Aktardı' };
const DAY = 24 * 60 * 60 * 1000;

function waited(since, now) {
  // Takvim günü sayılır: dün 17.00'de gelen iş bu sabah 1 gündür bekliyordur, 24 saat dolması beklenmez
  const day = (date) => Date.parse(localIsoDate(date));
  const days = Math.round((day(now) - day(new Date(since))) / DAY);
  return days < 1 ? 'bugünden beri' : `${days} gündür`;
}

/** Belgenin ilk satırı otomatik kontroldür; sonrakiler sürecin adımlarıdır. Son adım bitmediyse belge orada bekler. */
export function approvalSteps(document, now = new Date()) {
  if (!document.steps?.length) return [];
  return [
    { key: 'kontrol', name: 'Otomatik kontroller', state: 'done', text: 'Sistem', at: document.receivedAt },
    ...document.steps.map((s, i) => {
      const key = `${s.nodeId}-${i}`;
      if (!s.completedAt) {
        const who = ROLE_LABELS[s.role] ?? s.role;
        const person = s.nodeId === 'inceleme' && document.assignedToName ? `${document.assignedToName} (${who})` : who;
        return { key, name: s.name, state: 'waiting', text: `Şu an ${person} bekleniyor, ${waited(s.enteredAt, now)}`, at: null };
      }
      return {
        key, name: s.name, state: s.result === 'RED' ? 'rejected' : 'done', at: s.completedAt,
        text: s.result === 'SURE_DOLDU' ? 'Yanıt süresi dolduğu için kabul edilmiş sayıldı'
          : [s.completedByName, RESULTS[s.result]].filter(Boolean).join(' · '),
      };
    }),
  ];
}
