import { describe, expect, it } from 'vitest';
import { closingText } from './radar.js';

describe('radar', () => {
  it('kapanış metni kimin neden kapattığını söyler', () => {
    expect(closingText({ status: 'OPEN' })).toBeNull();
    expect(closingText({ status: 'RESOLVED', closedByName: null })).toMatch(/kendiliğinden/);
    expect(closingText({ status: 'RESOLVED', closedByName: 'Ayşe', closeNote: 'fark alındı' })).toBe('Ayşe çözdü: fark alındı');
    expect(closingText({ status: 'FALSE_ALARM', closedByName: 'Ayşe', falseAlarmReason: 'numune' })).toBe('Ayşe yanlış alarm saydı: numune');
  });
});
