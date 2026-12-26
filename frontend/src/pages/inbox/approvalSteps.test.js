import { describe, expect, it } from 'vitest';
import { approvalSteps } from './approvalSteps.js';

const now = new Date('2027-03-10T12:00:00Z');

describe('approvalSteps', () => {
  it('bekleyen adımda kimin ne kadar süredir beklendiğini yazar', () => {
    const rows = approvalSteps({
      receivedAt: '2027-03-07T09:00:00Z',
      steps: [
        { nodeId: 'inceleme', name: 'Muhasebe incelemesi', role: 'MUHASEBE', enteredAt: '2027-03-07T09:00:00Z', completedAt: '2027-03-08T09:00:00Z', completedByName: 'Mehmet Demir', result: 'KABUL' },
        { nodeId: 'yoneticiOnayi', name: 'Yönetici onayı', role: 'YONETICI', enteredAt: '2027-03-08T09:00:00Z' },
      ],
    }, now);
    expect(rows.map((r) => r.state)).toEqual(['done', 'done', 'waiting']);
    expect(rows[1].text).toBe('Mehmet Demir · Kabul etti');
    expect(rows[2].text).toBe('Şu an Yönetici bekleniyor, 2 gündür');
  });

  it('süreçten önce alınmış belgede bölüm boş kalır', () => {
    expect(approvalSteps({ steps: [] }, now)).toEqual([]);
  });
});
