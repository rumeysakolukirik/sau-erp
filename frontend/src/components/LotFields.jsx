import { api } from '../api/client.js';
import { useApi } from '../hooks/useApi.js';
import { formatUnit, formatDate, formatQty } from '../utils/format.js';
import Field from './Field.jsx';

/** Gelen malın partisi ve tarihi (BR-30). */
export function LotFields({ value, onChange, errors = {} }) {
  return (
    <>
      <Field label="Parti no" required error={errors.lotNo}>
        <input value={value.lotNo ?? ''} onChange={(e) => onChange({ lotNo: e.target.value })} maxLength={50} />
      </Field>
      <Field label="Son kullanma tarihi" required error={errors.expiryDate}>
        <input type="date" value={value.expiryDate ?? ''} onChange={(e) => onChange({ expiryDate: e.target.value })} />
      </Field>
    </>
  );
}

/** Depodaki partiler, tarihi en yakın olan önce. */
export function LotSelect({ productId, warehouseId, value, onChange, empty, includeExpired = false }) {
  const lots = useApi(
    (signal) => (warehouseId ? api.get('/stock/lots', { productId, warehouseId, ...(includeExpired ? {} : { status: 'OK,NEAR,ALLOWED' }) }, { signal }) : Promise.resolve([])),
    [productId, warehouseId, includeExpired],
  );
  return (
    <select value={value} onChange={(e) => onChange(e.target.value)}>
      <option value="">{empty}</option>
      {lots.data?.map((l) => (
        <option key={l.lotId} value={l.lotId}>
          {l.lotNo} · {formatDate(l.expiryDate)} · {formatQty(l.quantity)} {formatUnit(l.unitCode)}
        </option>
      ))}
    </select>
  );
}

/** İrsaliye satırının parti alanları; takip edilmeyen üründe hiçbiri gönderilmez. */
export function lotBody(line, outgoing) {
  if (!line.product?.expiryKind) return {};
  if (!outgoing) return { lotNo: line.lotNo || null, expiryDate: line.expiryDate || null };
  return line.lotId ? { lotId: Number(line.lotId), lotReason: line.lotReason || null } : {};
}
