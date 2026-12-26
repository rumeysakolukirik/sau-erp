import { formatUnit } from '../utils/format.js';
import { api } from './client.js';

// SearchSelect için arama fonksiyonları; signal eskiyen aramayı iptal eder
export const searchProducts = (q, extra = {}, signal) =>
  api.get('/products', { q, active: true, size: 15, ...extra }, { signal }).then((r) => r.items);

export const searchParties = (q, role, signal) =>
  api.get('/parties', { q, active: true, size: 15, ...(role ? { role } : {}) }, { signal }).then((r) => r.items);

export const productLabel = (p) => `${p.code} · ${p.name} (${formatUnit(p.unitCode)})`;
export const partyLabel = (p) => `${p.code} · ${p.displayName}`;
