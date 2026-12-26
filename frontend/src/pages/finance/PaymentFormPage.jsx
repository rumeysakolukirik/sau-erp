import { useEffect, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import { partyLabel, searchParties } from '../../api/lookups.js';
import Field from '../../components/Field.jsx';
import RateField from '../../components/RateField.jsx';
import SearchSelect from '../../components/SearchSelect.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, fieldErrors, formatMoney } from '../../utils/format.js';
import { newIdempotencyKey } from '../../utils/idempotency.js';
import { localIsoDate } from '../../utils/returnDraft.js';
import OpenInvoicesTable from './OpenInvoicesTable.jsx';
import { toast } from '../../utils/toast.js';

/** Tahsilat / ödeme fişi: yöntem, hesap veya çek/senet, açık faturalara kapama (FIN-02..04). */
export default function PaymentFormPage() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const direction = params.get('direction') === 'PAYMENT' ? 'PAYMENT' : 'COLLECTION';
  const collection = direction === 'COLLECTION';
  const accounts = useApi(() => api.get('/treasury-accounts'));
  const [party, setParty] = useState(null);
  const [form, setForm] = useState({ method: 'CASH', accountId: '', paymentDate: localIsoDate(), amount: '', currencyCode: 'TRY', exchangeRate: '', description: '' });
  const [doc, setDoc] = useState({ serialNo: '', drawerName: '', bankName: '', branchName: '', dueDate: '' });
  const [endorseId, setEndorseId] = useState('');
  const [mode, setMode] = useState('auto');
  const [amounts, setAmounts] = useState({});
  const [openInvoices, setOpenInvoices] = useState([]);
  const [portfolio, setPortfolio] = useState([]);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [saving, setSaving] = useState(false);
  const [idempotencyKey] = useState(() => newIdempotencyKey());

  useEffect(() => {
    const pid = params.get('partyId');
    if (pid) api.get(`/parties/${pid}`).then((p) => setParty(p)).catch(() => {});
  }, [params]);

  useEffect(() => {
    if (!party) return;
    api.get(`/parties/${party.id}/open-invoices`, { direction }).then(setOpenInvoices).catch(() => setOpenInvoices([]));
    setAmounts({});
  }, [party, direction]);

  useEffect(() => {
    if (!collection && form.method === 'CHEQUE') {
      api.get('/cheques', { direction: 'RECEIVED', status: 'PORTFOLIO', size: 100 }).then((r) => setPortfolio(r.items)).catch(() => {});
    }
  }, [collection, form.method]);

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const isDocument = form.method === 'CHEQUE' || form.method === 'PROMISSORY_NOTE';
  const needsAccount = !isDocument || (!collection && form.method === 'CHEQUE' && !endorseId);
  const accountChoices = (accounts.data ?? []).filter((a) => a.active && a.currencyCode === form.currencyCode
    && (isDocument ? a.accountType === 'BANK' : form.method === 'CASH' ? a.accountType === 'CASH' : a.accountType === 'BANK'));
  const allocTotal = Object.values(amounts).reduce((s, v) => s + (Number(v) || 0), 0);

  const pickEndorse = (value) => {
    setEndorseId(value);
    const c = portfolio.find((x) => String(x.id) === value);
    if (c) setForm({ ...form, amount: c.amount, currencyCode: c.currencyCode, exchangeRate: c.currencyCode === form.currencyCode ? form.exchangeRate : '' });
  };

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    setSaving(true);
    const body = {
      direction,
      method: form.method,
      partyId: party?.id ?? null,
      accountId: needsAccount && form.accountId ? Number(form.accountId) : null,
      paymentDate: form.paymentDate,
      amount: Number(form.amount),
      currencyCode: form.currencyCode,
      exchangeRate: form.currencyCode === 'TRY' ? null : Number(form.exchangeRate) || null,
      description: form.description || null,
      document: isDocument && !endorseId ? { ...doc, drawerName: doc.drawerName || null, bankName: doc.bankName || null,
        branchName: doc.branchName || null, dueDate: doc.dueDate || null } : null,
      endorseChequeId: endorseId ? Number(endorseId) : null,
      autoAllocate: mode === 'auto',
      allocations: mode === 'manual'
        ? Object.entries(amounts).filter(([, v]) => Number(v) > 0).map(([invoiceId, v]) => ({ invoiceId: Number(invoiceId), amount: Number(v) }))
        : null,
    };
    try {
      const p = await api.post('/payments', body, { idempotencyKey });
      toast('Fiş kaydedildi');
      navigate(`/finans/fisler/${p.id}`);
    } catch (err) {
      setMessage([err.message, ...(err.details ?? []).map((d) => d.message)].join(' · '));
      setErrors(fieldErrors(err));
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit}>
      <div className="page-head">
        <h1>{collection ? 'Tahsilat' : 'Ödeme'}</h1>
        <div className="actions">
          <Link className="button" to="/finans/fisler">Vazgeç</Link>
          <button type="submit" className="primary" disabled={saving}>{saving ? 'Kaydediliyor…' : 'Kaydet'}</button>
        </div>
      </div>
      {message && <div className="alert">{message}</div>}
      <section className="card form-grid">
        <Field label={collection ? 'Müşteri' : 'Tedarikçi / alıcı'} required wide error={errors.partyId}>
          <SearchSelect value={party} onChange={setParty} search={(q, signal) => searchParties(q, undefined, signal)} label={partyLabel} />
        </Field>
        <Field label="Yöntem" required>
          <select value={form.method} onChange={(e) => { setEndorseId(''); setForm({ ...form, method: e.target.value, accountId: '' }); }}>
            <option value="CASH">Nakit</option>
            <option value="BANK_TRANSFER">Havale / EFT</option>
            <option value="CREDIT_CARD">Kredi kartı</option>
            <option value="CHEQUE">Çek</option>
            <option value="PROMISSORY_NOTE">Senet</option>
          </select>
        </Field>
        <Field label="Tarih" required error={errors.paymentDate}>
          <input type="date" value={form.paymentDate} onChange={set('paymentDate')} />
        </Field>
        <Field label="Para birimi">
          <select value={form.currencyCode} onChange={(e) => setForm({ ...form, currencyCode: e.target.value, exchangeRate: '' })} disabled={Boolean(endorseId)}>
            <option>TRY</option>
            <option>USD</option>
            <option>EUR</option>
          </select>
        </Field>
        {form.currencyCode !== 'TRY' && (
          <RateField currency={form.currencyCode} date={form.paymentDate} value={form.exchangeRate}
            onChange={(v) => setForm((f) => ({ ...f, exchangeRate: v }))} error={errors.exchangeRate} />
        )}
        <Field label="Tutar" required error={errors.amount}>
          <input type="number" min="0.01" step="0.01" value={form.amount} onChange={set('amount')} disabled={Boolean(endorseId)} />
        </Field>
        {!collection && form.method === 'CHEQUE' && (
          <Field label="Portföyden ciro (boş: kendi çekimiz)" wide>
            <select value={endorseId} onChange={(e) => pickEndorse(e.target.value)}>
              <option value="">Kendi çekimizi vereceğim</option>
              {portfolio.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.serialNo} · {c.partyName} · {formatAmount(c.amount, c.currencyCode)} · vade {c.dueDate}
                </option>
              ))}
            </select>
          </Field>
        )}
        {needsAccount && (
          <Field label={isDocument ? 'Çekin bağlı olduğu banka hesabı' : 'Kasa / banka hesabı'} required error={errors.accountId}>
            <select value={form.accountId} onChange={set('accountId')}>
              <option value="">Seçiniz</option>
              {accountChoices.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.code} · {a.name} ({formatMoney(a.balance)})
                </option>
              ))}
            </select>
          </Field>
        )}
        {isDocument && !endorseId && (
          <>
            <Field label="Seri no" required error={errors['document.serialNo']}>
              <input value={doc.serialNo} onChange={(e) => setDoc({ ...doc, serialNo: e.target.value })} />
            </Field>
            <Field label="Vade" required error={errors['document.dueDate']}>
              <input type="date" value={doc.dueDate} onChange={(e) => setDoc({ ...doc, dueDate: e.target.value })} />
            </Field>
            {collection && (
              <Field label="Keşideci">
                <input value={doc.drawerName} onChange={(e) => setDoc({ ...doc, drawerName: e.target.value })} placeholder="Boşsa cari unvanı" />
              </Field>
            )}
            {form.method === 'CHEQUE' && (
              <>
                <Field label="Banka">
                  <input value={doc.bankName} onChange={(e) => setDoc({ ...doc, bankName: e.target.value })} />
                </Field>
                <Field label="Şube">
                  <input value={doc.branchName} onChange={(e) => setDoc({ ...doc, branchName: e.target.value })} />
                </Field>
              </>
            )}
          </>
        )}
        <Field label="Açıklama" wide>
          <input value={form.description} onChange={set('description')} maxLength={500} />
        </Field>
      </section>
      {party && (
        <section className="card">
          <div className="page-head">
            <h2>Fatura kapama</h2>
            <div className="filters">
              <label className="check"><input type="radio" checked={mode === 'auto'} onChange={() => setMode('auto')} /> En eski vadeden otomatik</label>
              <label className="check"><input type="radio" checked={mode === 'manual'} onChange={() => setMode('manual')} /> Elle</label>
              <label className="check"><input type="radio" checked={mode === 'none'} onChange={() => setMode('none')} /> Şimdilik kapama yok (avans)</label>
            </div>
          </div>
          <OpenInvoicesTable rows={openInvoices} amounts={mode === 'manual' ? amounts : null} onChange={setAmounts} />
          {mode === 'manual' && (
            <p className={`num ${allocTotal > Number(form.amount || 0) ? 'debt' : ''}`}>
              Dağıtılan {formatMoney(allocTotal)} / {formatMoney(Number(form.amount || 0))}
            </p>
          )}
        </section>
      )}
    </form>
  );
}
