import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import { productLabel, searchProducts } from '../../api/lookups.js';
import Field from '../../components/Field.jsx';
import SearchSelect from '../../components/SearchSelect.jsx';
import { LotFields, LotSelect } from '../../components/LotFields.jsx';
import { useApi } from '../../hooks/useApi.js';
import { useIdempotentSubmit } from '../../hooks/useIdempotentSubmit.js';
import { fieldErrors, formatQty } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';

const goodsOnly = (q, signal) => searchProducts(q, { type: 'GOODS' }, signal).then((items) => items.filter((p) => p.trackStock));

function ManualMovement({ warehouses }) {
  const [form, setForm] = useState({ product: null, warehouseId: '', movementType: 'OPENING', movementDate: localIsoDate(), quantity: '', unitCost: '', description: '', lotNo: '', expiryDate: '', lotId: '' });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const { submit: send, saving } = useIdempotentSubmit();
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const tracked = Boolean(form.product?.expiryKind);
  const incoming = Number(form.quantity) >= 0;

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    try {
      const m = await send((options) => api.post('/stock/movements', {
        productId: form.product?.id,
        warehouseId: Number(form.warehouseId) || null,
        movementType: form.movementType,
        movementDate: form.movementDate,
        quantity: Number(form.quantity),
        unitCost: form.unitCost === '' ? null : Number(form.unitCost),
        description: form.description,
        ...(tracked && (incoming ? { lotNo: form.lotNo, expiryDate: form.expiryDate || null } : { lotId: Number(form.lotId) || null })),
      }, options));
      setMessage({ ok: true, text: `Kaydedildi: ${m.productCode} ${formatQty(m.quantity)} (${m.warehouseCode})` });
      setForm({ ...form, quantity: '', unitCost: '', description: '', lotNo: '', expiryDate: '', lotId: '' });
      setErrors({});
    } catch (err) {
      setMessage({ ok: false, text: err.message });
      setErrors(fieldErrors(err));
    }
  };

  return (
    <section className="card">
      <h2>Açılış / sayım farkı</h2>
      {message && <div className={message.ok ? 'info' : 'alert'}>{message.text}</div>}
      <form className="form-grid" onSubmit={submit}>
        <Field label="Ürün" required error={errors.productId} wide>
          <SearchSelect value={form.product} onChange={(product) => setForm({ ...form, product, lotId: '' })} search={goodsOnly} label={productLabel} />
        </Field>
        <Field label="Depo" required error={errors.warehouseId}>
          <select value={form.warehouseId} onChange={(e) => setForm({ ...form, warehouseId: e.target.value, lotId: '' })}>
            <option value="">Seçiniz</option>
            {warehouses.map((w) => (
              <option key={w.id} value={w.id}>
                {w.code}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Tür" required error={errors.movementType}>
          <select value={form.movementType} onChange={set('movementType')}>
            <option value="OPENING">Açılış</option>
            <option value="COUNT_ADJ">Sayım farkı (+ fazla / − eksik)</option>
          </select>
        </Field>
        <Field label="Tarih" required error={errors.movementDate}>
          <input type="date" value={form.movementDate} onChange={set('movementDate')} />
        </Field>
        <Field label="Miktar" required error={errors.quantity}>
          <input type="number" step="0.0001" value={form.quantity} onChange={set('quantity')} />
        </Field>
        {tracked && incoming && <LotFields value={form} onChange={(patch) => setForm({ ...form, ...patch })} errors={errors} />}
        {tracked && !incoming && (
          <Field label="Eksik çıkan parti" required error={errors.lotId}>
            <LotSelect productId={form.product.id} warehouseId={form.warehouseId} value={form.lotId}
              onChange={(lotId) => setForm({ ...form, lotId })} empty="Parti seçin" includeExpired />
          </Field>
        )}
        <Field label="Birim maliyet" error={errors.unitCost}>
          <input type="number" min="0" step="0.0001" value={form.unitCost} onChange={set('unitCost')} />
        </Field>
        <Field label="Açıklama" required error={errors.description} wide>
          <input value={form.description} onChange={set('description')} maxLength={500} />
        </Field>
        <div className="wide">
          <button type="submit" className="primary" disabled={saving}>
            {saving ? 'Kaydediliyor…' : 'Hareketi kaydet'}
          </button>
        </div>
      </form>
    </section>
  );
}

function Transfer({ warehouses }) {
  const [form, setForm] = useState({ fromWarehouseId: '', toWarehouseId: '', movementDate: localIsoDate(), description: '' });
  const [lines, setLines] = useState([{ product: null, quantity: '' }]);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const setLine = (i, patch) => setLines(lines.map((l, idx) => (idx === i ? { ...l, ...patch } : l)));

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    try {
      const res = await api.post('/stock/transfers', {
        fromWarehouseId: Number(form.fromWarehouseId) || null,
        toWarehouseId: Number(form.toWarehouseId) || null,
        movementDate: form.movementDate,
        description: form.description || null,
        lines: lines.filter((l) => l.product).map((l) => ({ productId: l.product.id, quantity: Number(l.quantity) })),
      });
      setMessage({ ok: true, text: `Transfer tamamlandı (${res.movements.length / 2} kalem).` });
      setLines([{ product: null, quantity: '' }]);
      setErrors({});
    } catch (err) {
      setMessage({ ok: false, text: err.message });
      setErrors(fieldErrors(err));
    }
  };

  return (
    <section className="card">
      <h2>Merkez depoları arası transfer</h2>
      <p className="muted">Şubeye giden mal için <Link to="/stok/transferler/yeni">Şubeye mal gönder</Link> ekranını kullanın.</p>
      {message && <div className={message.ok ? 'info' : 'alert'}>{message.text}</div>}
      <form onSubmit={submit}>
        <div className="form-grid">
          {['fromWarehouseId', 'toWarehouseId'].map((k) => (
            <Field key={k} label={k === 'fromWarehouseId' ? 'Kaynak depo' : 'Hedef depo'} required error={errors[k]}>
              <select value={form[k]} onChange={set(k)}>
                <option value="">Seçiniz</option>
                {warehouses.map((w) => (
                  <option key={w.id} value={w.id}>
                    {w.code}
                  </option>
                ))}
              </select>
            </Field>
          ))}
          <Field label="Tarih" required error={errors.movementDate}>
            <input type="date" value={form.movementDate} onChange={set('movementDate')} />
          </Field>
          <Field label="Açıklama" error={errors.description}>
            <input value={form.description} onChange={set('description')} maxLength={500} />
          </Field>
        </div>
        {errors.lines && <div className="alert">{errors.lines}</div>}
        {lines.map((l, i) => (
          <div key={i} className="form-grid sub">
            <Field label={`Ürün ${i + 1}`} wide error={errors[`lines[${i}].productId`]}>
              <SearchSelect value={l.product} onChange={(product) => setLine(i, { product })} search={goodsOnly} label={productLabel} />
            </Field>
            <Field label="Miktar" error={errors[`lines[${i}].quantity`]}>
              <input type="number" min="0" step="0.0001" value={l.quantity} onChange={(e) => setLine(i, { quantity: e.target.value })} />
            </Field>
            <button type="button" className="link-button danger" onClick={() => setLines(lines.filter((_, idx) => idx !== i))}>
              Kaldır
            </button>
          </div>
        ))}
        <div className="actions">
          <button type="button" onClick={() => setLines([...lines, { product: null, quantity: '' }])}>
            + Kalem
          </button>
          <button type="submit" className="primary">
            Transferi kaydet
          </button>
        </div>
      </form>
    </section>
  );
}

export default function StockOperationsPage() {
  const warehouses = useApi(() => api.get('/warehouses'));
  const active = (warehouses.data ?? []).filter((w) => w.active);
  return (
    <>
      <h1>Stok İşlemleri</h1>
      <ManualMovement warehouses={active} />
      <Transfer warehouses={active.filter((w) => w.kind === 'CENTRAL')} />
    </>
  );
}
