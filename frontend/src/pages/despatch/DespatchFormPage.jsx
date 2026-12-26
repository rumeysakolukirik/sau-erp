import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import { partyLabel, productLabel, searchParties, searchProducts } from '../../api/lookups.js';
import Field from '../../components/Field.jsx';
import { lotBody, LotFields, LotSelect } from '../../components/LotFields.jsx';
import SearchSelect from '../../components/SearchSelect.jsx';
import { localIsoDate } from '../../utils/returnDraft.js';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { DESPATCH_PURPOSES, fieldErrors } from '../../utils/format.js';
import { toast } from '../../utils/toast.js';

const today = localIsoDate;

/** İrsaliye taslağı oluşturma / düzenleme. Onay ayrı ekranda (detay) yapılır. */
export default function DespatchFormPage() {
  const { id } = useParams();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const { hasRole } = useAuth();
  const canIn = hasRole('DEPO');
  const warehouses = useApi(() => api.get('/warehouses'));
  const [form, setForm] = useState({ direction: 'OUT', despatchNo: '', party: null, warehouseId: '', despatchDate: today(), purpose: 'SALE', description: '', version: null });
  const [lines, setLines] = useState([{ product: null, quantity: '' }]);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  useEffect(() => {
    if (!editing) return;
    api
      .get(`/despatches/${id}`)
      .then((d) => {
        setForm({
          direction: d.direction,
          despatchNo: d.direction === 'IN' ? d.despatchNo : '',
          party: { id: d.partyId, code: d.partyCode, displayName: d.partyName },
          warehouseId: d.warehouseId,
          despatchDate: d.despatchDate,
          purpose: d.purpose,
          description: d.description ?? '',
          version: d.version,
        });
        setLines(d.lines.map((l) => ({ product: { id: l.productId, code: l.productCode, name: l.productName, unitCode: l.unitCode, expiryKind: l.expiryKind }, quantity: l.quantity, lotNo: l.lotNo ?? '', expiryDate: l.expiryDate ?? '', lotId: l.lotId ?? '', lotReason: l.lotReason ?? '' })));
      })
      .catch((e) => setMessage(e.message));
  }, [editing, id]);

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  // Parti ürüne aittir; ürün değişince eski parti seçimi de temizlenir
  const setLine = (i, patch) => setLines(lines.map((l, idx) => (idx === i
    ? { ...l, ...('product' in patch && { lotId: '', lotReason: '' }), ...patch } : l)));
  const outgoing = form.direction === 'OUT';
  // Parti depoya aittir; depo değişince eski seçim ekranda görünmeden sunucuya gitmesin
  const pickWarehouse = (e) => {
    setForm({ ...form, warehouseId: e.target.value });
    setLines(lines.map((l) => ({ ...l, lotId: '', lotReason: '' })));
  };

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    const body = {
      direction: form.direction,
      despatchNo: outgoing ? null : form.despatchNo,
      partyId: form.party?.id ?? null,
      warehouseId: Number(form.warehouseId) || null,
      despatchDate: form.despatchDate,
      purpose: outgoing ? form.purpose : null,
      description: form.description || null,
      lines: lines.filter((l) => l.product).map((l) => ({ productId: l.product.id, quantity: Number(l.quantity), ...lotBody(l, outgoing) })),
      version: form.version,
    };
    try {
      const saved = editing ? await api.put(`/despatches/${id}`, body) : await api.post('/despatches', body);
      toast('İrsaliye taslağı kaydedildi');
      navigate(`/irsaliyeler/${saved.id}`);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  return (
    <form onSubmit={submit}>
      <div className="page-head">
        <h1>{editing ? 'İrsaliye taslağını düzenle' : 'Yeni irsaliye'}</h1>
        <div className="actions">
          <Link className="button" to={editing ? `/irsaliyeler/${id}` : '/irsaliyeler'}>
            Vazgeç
          </Link>
          <button type="submit" className="primary">
            Taslağı kaydet
          </button>
        </div>
      </div>
      {message && <div className="alert">{message}</div>}
      <section className="card form-grid">
        <Field label="Yön" required error={errors.direction}>
          <select value={form.direction} onChange={(e) => setForm({ ...form, direction: e.target.value, party: null })} disabled={editing || !canIn}>
            <option value="OUT">Satış (stoktan çıkış)</option>
            <option value="IN">Alış (stoğa giriş)</option>
          </select>
        </Field>
        {!outgoing && (
          <Field label="Tedarikçi irsaliye no" required error={errors.despatchNo}>
            <input value={form.despatchNo} onChange={set('despatchNo')} maxLength={30} />
          </Field>
        )}
        <Field label={outgoing ? 'Müşteri' : 'Tedarikçi'} required error={errors.partyId} wide>
          <SearchSelect
            value={form.party}
            onChange={(party) => setForm({ ...form, party })}
            search={(q, signal) => searchParties(q, outgoing ? 'CUSTOMER' : 'SUPPLIER', signal)}
            label={partyLabel}
          />
        </Field>
        <Field label="Depo" required error={errors.warehouseId}>
          <select value={form.warehouseId} onChange={pickWarehouse}>
            <option value="">Seçiniz</option>
            {warehouses.data?.filter((w) => w.active).map((w) => (
              <option key={w.id} value={w.id}>
                {w.code} · {w.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Tarih" required error={errors.despatchDate}>
          <input type="date" value={form.despatchDate} onChange={set('despatchDate')} />
        </Field>
        {outgoing && (
          <Field label="Amaç" error={errors.purpose}>
            <select value={form.purpose} onChange={set('purpose')}>
              {Object.entries(DESPATCH_PURPOSES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
          </Field>
        )}
        <Field label="Açıklama" error={errors.description} wide>
          <input value={form.description} onChange={set('description')} maxLength={500} />
        </Field>
      </section>
      <section className="card">
        <div className="page-head">
          <h2>Kalemler</h2>
          <button type="button" onClick={() => setLines([...lines, { product: null, quantity: '' }])}>
            + Kalem
          </button>
        </div>
        {errors.lines && <div className="alert">{errors.lines}</div>}
        {lines.map((l, i) => (
          <div key={i} className="form-grid sub">
            <Field label={`Ürün ${i + 1}`} wide error={errors[`lines[${i}].productId`]}>
              <SearchSelect value={l.product} onChange={(product) => setLine(i, { product })} search={(q, signal) => searchProducts(q, {}, signal)} label={productLabel} />
            </Field>
            <Field label="Miktar" error={errors[`lines[${i}].quantity`]}>
              <input type="number" min="0" step="0.0001" value={l.quantity} onChange={(e) => setLine(i, { quantity: e.target.value })} />
            </Field>
            {l.product?.expiryKind && !outgoing && (
              <LotFields value={l} onChange={(patch) => setLine(i, patch)} errors={{ lotNo: errors[`lines[${i}].lotNo`], expiryDate: errors[`lines[${i}].expiryDate`] }} />
            )}
            {l.product?.expiryKind && outgoing && (
              <>
                <Field label="Parti">
                  <LotSelect productId={l.product.id} warehouseId={form.warehouseId} value={l.lotId ?? ''} onChange={(lotId) => setLine(i, { lotId })}
                    empty="Tarihi en yakın olan (önerilen)" />
                </Field>
                {l.lotId && (
                  <Field label="Neden bu parti?">
                    <input value={l.lotReason ?? ''} onChange={(e) => setLine(i, { lotReason: e.target.value })} maxLength={300} />
                  </Field>
                )}
              </>
            )}
            <button type="button" className="link-button danger" onClick={() => setLines(lines.filter((_, idx) => idx !== i))}>
              Kaldır
            </button>
          </div>
        ))}
      </section>
    </form>
  );
}
