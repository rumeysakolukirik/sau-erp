import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../../api/client.js';
import { productLabel, searchProducts } from '../../api/lookups.js';
import Field from '../../components/Field.jsx';
import SearchSelect from '../../components/SearchSelect.jsx';
import { useApi } from '../../hooks/useApi.js';
import { fieldErrors } from '../../utils/format.js';

const goodsOnly = (q, signal) => searchProducts(q, { type: 'GOODS' }, signal);
const EMPTY = { product: null, quantity: '' };

/** Merkezden şubeye dağıtım (BR-33): kendi şubesine fatura değil sevk irsaliyesi kesilir. */
export default function TransferFormPage() {
  const navigate = useNavigate();
  const warehouses = useApi(() => api.get('/warehouses'));
  const [form, setForm] = useState({ fromWarehouseId: '', toWarehouseId: '', note: '' });
  const [lines, setLines] = useState([EMPTY]);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const active = (warehouses.data ?? []).filter((w) => w.active);
  const centrals = active.filter((w) => w.kind === 'CENTRAL');
  const fromId = form.fromWarehouseId || (centrals.length === 1 ? String(centrals[0].id) : '');
  const setLine = (i, patch) => setLines(lines.map((l, n) => (n === i ? { ...l, ...patch } : l)));

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    try {
      const t = await api.post('/transfers', {
        fromWarehouseId: Number(fromId) || null, toWarehouseId: Number(form.toWarehouseId) || null, note: form.note || null,
        lines: lines.filter((l) => l.product).map((l) => ({ productId: l.product.id, quantity: Number(l.quantity) })),
      });
      navigate(`/stok/transferler/${t.id}`);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  const place = (key, label, options, value) => (
    <Field label={label} required error={errors[key]}>
      <select value={value} onChange={(e) => setForm({ ...form, [key]: e.target.value })}>
        <option value="">Seçiniz</option>
        {options.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
      </select>
    </Field>
  );

  return (
    <>
      <h1>Şubeye mal gönder</h1>
      {message && <div className="alert">{message}</div>}
      <form className="card" onSubmit={submit}>
        <div className="form-grid">
          {place('fromWarehouseId', 'Gönderen depo', centrals, fromId)}
          {place('toWarehouseId', 'Alan şube', active.filter((w) => w.kind === 'BRANCH'), form.toWarehouseId)}
          <Field label="Not" error={errors.note}>
            <input value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} maxLength={500} />
          </Field>
        </div>
        {errors.lines && <div className="alert">En az bir ürün ekleyin.</div>}
        {lines.map((l, i) => (
          <div key={i} className="form-grid sub">
            <Field label={`Ürün ${i + 1}`} wide error={errors[`lines[${i}].productId`]}>
              <SearchSelect value={l.product} onChange={(product) => setLine(i, { product })} search={goodsOnly} label={productLabel} />
            </Field>
            <Field label="Miktar" error={errors[`lines[${i}].quantity`]}>
              <input type="number" min="0" step="0.0001" value={l.quantity} onChange={(e) => setLine(i, { quantity: e.target.value })} />
            </Field>
            {lines.length > 1 && (
              <button type="button" className="link-button danger" onClick={() => setLines(lines.filter((_, n) => n !== i))}>Kaldır</button>
            )}
          </div>
        ))}
        <p className="muted">Parti seçilmez; sevk ederken tarihi en yakın olan parti kendiliğinden çıkar.</p>
        <div className="actions">
          <button type="button" onClick={() => setLines([...lines, EMPTY])}>+ Ürün</button>
          <button type="submit" className="primary">Dağıtımı hazırla</button>
        </div>
      </form>
    </>
  );
}
