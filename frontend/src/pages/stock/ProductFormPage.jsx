import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import Field from '../../components/Field.jsx';
import { useApi } from '../../hooks/useApi.js';
import { passiveSuffix, selectable } from '../../utils/definitions.js';
import { EXPIRY_KINDS, fieldErrors } from '../../utils/format.js';
import { toast } from '../../utils/toast.js';

const EMPTY = {
  code: '', name: '', productType: 'GOODS', unitId: '', vatRateId: '', barcode: '',
  purchasePrice: '', salesPrice: '', currencyCode: 'TRY', trackStock: true, minStock: '', expiryKind: '', expiryWarnDays: '', version: null,
};
const toNull = (v) => (v === '' || v === undefined ? null : v);

export default function ProductFormPage() {
  const { id } = useParams();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const units = useApi(() => api.get('/definitions/units'));
  const vats = useApi(() => api.get('/definitions/vat-rates'));
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  useEffect(() => {
    if (!editing) return;
    api
      .get(`/products/${id}`)
      .then((p) => setForm(Object.fromEntries(Object.keys(EMPTY).map((k) => [k, p[k] ?? '']))))
      .catch((e) => setMessage(e.message));
  }, [editing, id]);

  useEffect(() => {
    if (!editing && units.data && vats.data && !form.unitId) {
      const adet = units.data.find((u) => u.code === 'ADET' && u.active);
      const kdv20 = vats.data.find((v) => Number(v.rate) === 20 && v.active);
      setForm((f) => ({ ...f, unitId: adet?.id ?? '', vatRateId: kdv20?.id ?? '' }));
    }
  }, [editing, units.data, vats.data, form.unitId]);

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.type === 'checkbox' ? e.target.checked : e.target.value });

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    const goods = form.productType === 'GOODS';
    const body = {
      ...form,
      unitId: Number(form.unitId),
      vatRateId: Number(form.vatRateId),
      barcode: toNull(form.barcode),
      purchasePrice: toNull(form.purchasePrice),
      salesPrice: toNull(form.salesPrice),
      trackStock: goods && form.trackStock,
      minStock: goods && form.trackStock ? toNull(form.minStock) : null,
      expiryKind: goods && form.trackStock ? toNull(form.expiryKind) : null,
      expiryWarnDays: goods && form.trackStock && form.expiryKind ? toNull(form.expiryWarnDays) : null,
      version: editing ? form.version : null,
    };
    try {
      const saved = editing ? await api.put(`/products/${id}`, body) : await api.post('/products', body);
      toast('Ürün kaydedildi');
      navigate(`/stok/urunler/${saved.id}`);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  return (
    <form onSubmit={submit}>
      <div className="page-head">
        <h1>{editing ? `Ürün düzenle: ${form.code}` : 'Yeni ürün / hizmet'}</h1>
        <div className="actions">
          <Link className="button" to={editing ? `/stok/urunler/${id}` : '/stok/urunler'}>
            Vazgeç
          </Link>
          <button type="submit" className="primary">
            Kaydet
          </button>
        </div>
      </div>
      {message && <div className="alert">{message}</div>}
      <section className="card form-grid">
        <Field label="Kod" required error={errors.code}>
          <input value={form.code} onChange={set('code')} maxLength={50} />
        </Field>
        <Field label="Ad" required error={errors.name} wide>
          <input value={form.name} onChange={set('name')} maxLength={250} />
        </Field>
        <Field label="Tür" required error={errors.productType}>
          <select value={form.productType} onChange={set('productType')}>
            <option value="GOODS">Mal</option>
            <option value="SERVICE">Hizmet</option>
          </select>
        </Field>
        <Field label="Birim" required error={errors.unitId}>
          <select value={form.unitId} onChange={set('unitId')}>
            <option value="">Seçiniz</option>
            {selectable(units.data, (u) => u.id === Number(form.unitId)).map((u) => (
              <option key={u.id} value={u.id}>
                {u.name} ({u.code}){passiveSuffix(u)}
              </option>
            ))}
          </select>
        </Field>
        <Field label="KDV" required error={errors.vatRateId}>
          <select value={form.vatRateId} onChange={set('vatRateId')}>
            <option value="">Seçiniz</option>
            {selectable(vats.data, (v) => v.id === Number(form.vatRateId)).map((v) => (
              <option key={v.id} value={v.id}>
                %{Number(v.rate)}{passiveSuffix(v)}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Barkod" error={errors.barcode}>
          <input value={form.barcode} onChange={set('barcode')} maxLength={50} />
        </Field>
        <Field label="Alış fiyatı" error={errors.purchasePrice}>
          <input type="number" min="0" step="0.0001" value={form.purchasePrice} onChange={set('purchasePrice')} />
        </Field>
        <Field label="Satış fiyatı" error={errors.salesPrice}>
          <input type="number" min="0" step="0.0001" value={form.salesPrice} onChange={set('salesPrice')} />
        </Field>
        <Field label="Para birimi" error={errors.currencyCode}>
          <select value={form.currencyCode} onChange={set('currencyCode')}>
            <option>TRY</option>
            <option>USD</option>
            <option>EUR</option>
          </select>
        </Field>
        {form.productType === 'GOODS' && (
          <>
            <label className="check">
              <input type="checkbox" checked={form.trackStock} onChange={set('trackStock')} /> Stok takibi yapılsın
            </label>
            {form.trackStock && (
              <Field label="Minimum stok" error={errors.minStock}>
                <input type="number" min="0" step="0.0001" value={form.minStock} onChange={set('minStock')} />
              </Field>
            )}
            {form.trackStock && (
              <Field label="Parti ve tarih takibi" error={errors.expiryKind}>
                <select value={form.expiryKind} onChange={set('expiryKind')}>
                  <option value="">Yok</option>
                  {Object.entries(EXPIRY_KINDS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                </select>
              </Field>
            )}
            {form.trackStock && form.expiryKind && (
              <Field label="Kaç gün kala uyarılsın" error={errors.expiryWarnDays}>
                <input type="number" min="0" max="365" value={form.expiryWarnDays} onChange={set('expiryWarnDays')} placeholder="Genel ayar" />
              </Field>
            )}
          </>
        )}
      </section>
    </form>
  );
}
