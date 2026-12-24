import { formatUnit } from '../utils/format.js';
import { api } from './client.js';

// SearchSelect için arama fonksiyonları
export const searchProducts = (q, extra = {}) =>
  api.get('/products', { q, active: true, size: 15, ...extra }).then((r) => r.items);

export const searchParties = (q, role) =>
  api.get('/parties', { q, active: true, size: 15, ...(role ? { role } : {}) }).then((r) => r.items);

export const productLabel = (p) => `${p.code} · ${p.name} (${formatUnit(p.unitCode)})`;
export const partyLabel = (p) => `${p.code} · ${p.displayName}`;
