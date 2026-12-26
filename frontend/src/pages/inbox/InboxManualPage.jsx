import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import Field from '../../components/Field.jsx';
import { fieldErrors, formatMoney } from '../../utils/format.js';
import { calculateTotals } from '../../utils/invoiceMath.js';
import { isValidTckn, isValidVkn } from '../../utils/taxId.js';

const today = () => new Date().toISOString().slice(0, 10);
const emptyLine = () => ({ description: '', sellerItemCode: '', quantity: 1, unitPrice: '', vatRate: 20 });

/** E-posta (PDF/XML) veya kâğıt ile gelen faturanın girişi (FKB-01, FKB-02). */
export default function InboxManualPage() {
  const navigate = useNavigate();
  const mailFileId = useSearchParams()[0].get('eposta');
  const [mailFile, setMailFile] = useState(null);
  const [form, setForm] = useState({ source: 'PAPER', senderTaxId: '', senderTitle: '', invoiceNo: '', issueDate: today(), dueDate: '', profile: '' });
  const [lines, setLines] = useState([emptyLine()]);
  const [file, setFile] = useState(null);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [saving, setSaving] = useState(false);
  const totals = useMemo(() => calculateTotals(lines), [lines]);

  // E-postayla gelen PDF: dosya zaten alındı, gönderen tedarikçi biliniyorsa kimliği hazır gelir
  useEffect(() => {
    if (!mailFileId) return undefined;
    let cancelled = false;
    api
      .get(`/inbox-mail/${mailFileId}`)
      .then((f) => {
        if (cancelled) return;
        setMailFile(f);
        setForm((old) => ({ ...old, source: 'EMAIL', senderTaxId: f.partyTaxId ?? '', senderTitle: f.partyName ?? '' }));
      })
      .catch((e) => !cancelled && setMessage(e.message));
    return () => {
      cancelled = true;
    };
  }, [mailFileId]);

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const setLine = (i, patch) => setLines(lines.map((l, idx) => (idx === i ? { ...l, ...patch } : l)));

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    const tax = form.senderTaxId.trim();
    if (!(tax.length === 10 ? isValidVkn(tax) : isValidTckn(tax))) {
      setErrors({ senderTaxId: 'Geçerli bir VKN (10) veya TCKN (11) giriniz' });
      return;
    }
    setSaving(true);
    try {
      const attachment = file && !mailFileId ? await api.upload('/attachments', file) : null;
      const doc = await api.post(mailFileId ? `/inbox-mail/${mailFileId}/complete` : '/inbox', {
        ...form,
        senderTaxId: tax,
        senderTitle: form.senderTitle || null,
        dueDate: form.dueDate || null,
        profile: form.profile || null,
        attachmentId: attachment?.id ?? null,
        lines: lines.map((l) => ({
          description: l.description,
          sellerItemCode: l.sellerItemCode || null,
          quantity: Number(l.quantity),
          unitPrice: Number(l.unitPrice),
          vatRate: Number(l.vatRate),
        })),
      });
      navigate(`/gelen-kutusu/${doc.id}`);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit}>
      <div className="page-head">
        <h1>{mailFileId ? 'E-postayla gelen faturanın bilgileri' : 'Kâğıt / e-posta fatura girişi'}</h1>
        <div className="actions">
          <Link className="button" to={mailFileId ? '/gelen-kutusu/posta' : '/gelen-kutusu'}>
            Vazgeç
          </Link>
          <button type="submit" className="primary" disabled={saving}>
            {saving ? 'Kaydediliyor…' : 'Gelen kutusuna kaydet'}
          </button>
        </div>
      </div>
      {message && <div className="alert">{message}</div>}
      {mailFile && (
        <div className="notice">
          <button
            type="button"
            className="link-button"
            onClick={() => api.openBlob(`/attachments/${mailFile.attachmentId}`).catch((e) => setMessage(e.message))}
          >
            {mailFile.fileName}
          </button>{' '}
          dosyasını açıp bilgileri buraya yazın. Gönderen: {mailFile.senderAddress}
        </div>
      )}
      <section className="card form-grid">
        <Field label="Kaynak" required>
          <select value={form.source} disabled={Boolean(mailFileId)} onChange={set('source')}>
            <option value="PAPER">Kâğıt (taranmış)</option>
            <option value="EMAIL">E-posta (PDF/XML)</option>
          </select>
        </Field>
        <Field label="Gönderen VKN/TCKN" required error={errors.senderTaxId}>
          <input value={form.senderTaxId} onChange={set('senderTaxId')} inputMode="numeric" maxLength={11} />
        </Field>
        <Field label="Gönderen unvanı" error={errors.senderTitle} wide>
          <input value={form.senderTitle} onChange={set('senderTitle')} maxLength={250} />
        </Field>
        <Field label="Fatura no" required error={errors.invoiceNo}>
          <input value={form.invoiceNo} onChange={set('invoiceNo')} maxLength={30} />
        </Field>
        <Field label="Fatura tarihi" required error={errors.issueDate}>
          <input type="date" value={form.issueDate} onChange={set('issueDate')} />
        </Field>
        <Field label="Vade" error={errors.dueDate}>
          <input type="date" value={form.dueDate} onChange={set('dueDate')} />
        </Field>
        <Field label="Senaryo" error={errors.profile}>
          <select value={form.profile} onChange={set('profile')}>
            <option value="">Kâğıt / bilinmiyor</option>
            <option value="EARSIVFATURA">e-Arşiv</option>
            <option value="TEMELFATURA">e-Fatura (temel)</option>
            <option value="TICARIFATURA">e-Fatura (ticari)</option>
          </select>
        </Field>
        {!mailFileId && (
          <Field label="Dosya (PDF, XML, PNG, JPEG — en fazla 10 MB)" wide error={errors.file}>
            <input type="file" accept=".pdf,.xml,.png,.jpg,.jpeg" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          </Field>
        )}
      </section>
      <section className="card">
        <div className="page-head">
          <h2>Kalemler</h2>
          <button type="button" onClick={() => setLines([...lines, emptyLine()])}>
            + Kalem
          </button>
        </div>
        {lines.map((l, i) => (
          <div key={i} className="form-grid sub">
            <Field label="Açıklama" required wide error={errors[`lines[${i}].description`]}>
              <input value={l.description} onChange={(e) => setLine(i, { description: e.target.value })} />
            </Field>
            <Field label="Tedarikçi ürün kodu">
              <input value={l.sellerItemCode} onChange={(e) => setLine(i, { sellerItemCode: e.target.value })} />
            </Field>
            <Field label="Miktar" required>
              <input type="number" min="0" step="0.0001" value={l.quantity} onChange={(e) => setLine(i, { quantity: e.target.value })} />
            </Field>
            <Field label="Birim fiyat" required>
              <input type="number" min="0" step="0.0001" value={l.unitPrice} onChange={(e) => setLine(i, { unitPrice: e.target.value })} />
            </Field>
            <Field label="KDV %">
              <select value={l.vatRate} onChange={(e) => setLine(i, { vatRate: e.target.value })}>
                {[0, 1, 10, 20].map((r) => (
                  <option key={r} value={r}>
                    %{r}
                  </option>
                ))}
              </select>
            </Field>
            <button type="button" className="link-button danger" onClick={() => setLines(lines.filter((_, idx) => idx !== i))}>
              Kaldır
            </button>
          </div>
        ))}
        <p className="num">
          Matrah {formatMoney(totals.net)} · KDV {formatMoney(totals.vat)} · <b>Toplam {formatMoney(totals.payable)}</b>
        </p>
      </section>
    </form>
  );
}
