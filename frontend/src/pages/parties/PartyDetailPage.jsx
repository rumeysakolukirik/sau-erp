import { useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import EmailHistory from '../../components/EmailHistory.jsx';
import Field from '../../components/Field.jsx';
import SendEmailForm from '../../components/SendEmailForm.jsx';
import WhyLink from '../../components/WhyLink.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { useIdempotentSubmit } from '../../hooks/useIdempotentSubmit.js';
import PartyFinancePanel from '../finance/PartyFinancePanel.jsx';
import { useVirtualRows } from '../../hooks/useVirtualRows.jsx';
import { formatDate, formatMoney, LEGAL_TYPES, PARTY_ROLES, TXN_SOURCES } from '../../utils/format.js';
import { backToList } from '../../utils/listUrl.js';
import { localIsoDate } from '../../utils/returnDraft.js';

const yearStart = () => `${new Date().getFullYear()}-01-01`;

function Statement({ partyId, email, reloadKey, onSent }) {
  const [range, setRange] = useState({ from: yearStart(), to: localIsoDate() });
  const [applied, setApplied] = useState(range);
  const st = useApi((signal) => api.get(`/parties/${partyId}/statement`, applied, { signal }), [partyId, applied.from, applied.to, reloadKey]);
  const v = useVirtualRows(st.data?.lines.length ?? 0);
  const [mailing, setMailing] = useState(false);
  const [message, setMessage] = useState(null);
  const query = new URLSearchParams(applied);

  return (
    <>
    {mailing && (
      <SendEmailForm title={`Ekstreyi PDF ekiyle gönder (${formatDate(applied.from)} - ${formatDate(applied.to)})`} defaultTo={email}
        onClose={() => setMailing(false)}
        onSend={async (body) => {
          await api.post(`/parties/${partyId}/statement/email?${query}`, body);
          setMailing(false);
          onSent();
        }} />
    )}
    <section className="card">
      {message && <div className="alert">{message}</div>}
      <div className="page-head">
        <h2>Cari ekstre (TL)</h2>
        <form
          className="filters"
          onSubmit={(e) => {
            e.preventDefault();
            setApplied(range);
          }}
        >
          <input type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} />
          <input type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} />
          <button type="submit">Getir</button>
          <button type="button" onClick={() => api.openBlob(`/parties/${partyId}/statement/pdf?${query}`).catch((err) => setMessage(err.message))}>PDF</button>
          <button type="button" onClick={() => setMailing(true)}>E-posta gönder</button>
        </form>
      </div>
      <DataState {...st}>
        {st.data && (
          <>
          <div {...v.scrollProps}>
          <table>
            <thead>
              <tr>
                <th>Tarih</th>
                <th>Vade</th>
                <th>Tür</th>
                <th>Açıklama</th>
                <th className="num">Borç</th>
                <th className="num">Alacak</th>
                <th className="num">Bakiye</th>
              </tr>
            </thead>
            <tbody>
              <tr className="muted">
                <td colSpan={6}>Devreden bakiye</td>
                <td className="num">{formatMoney(st.data.openingBalance)}</td>
              </tr>
              {v.pad('top', 7)}
              {st.data.lines.slice(v.start, v.end).map((l) => (
                <tr key={l.id}>
                  <td>{formatDate(l.txnDate)}</td>
                  <td>{formatDate(l.dueDate)}</td>
                  <td>{TXN_SOURCES[l.sourceType]}</td>
                  <td>{l.description}</td>
                  <td className="num">{Number(l.debit) ? formatMoney(l.debit) : ''}</td>
                  <td className="num">{Number(l.credit) ? formatMoney(l.credit) : ''}</td>
                  <td className="num">{formatMoney(l.balance)}</td>
                </tr>
              ))}
              {v.pad('bottom', 7)}
            </tbody>
            <tfoot>
              <tr>
                <th colSpan={4}>Toplam</th>
                <th className="num">{formatMoney(st.data.totalDebit)}</th>
                <th className="num">{formatMoney(st.data.totalCredit)}</th>
                <th className="num">{formatMoney(st.data.closingBalance)}</th>
              </tr>
            </tfoot>
          </table>
          </div>
          {v.enabled && <p className="virtual-note">{st.data.lines.length.toLocaleString('tr-TR')} hareket — hızlı kaydırma için yalnızca görünen satırlar çiziliyor.</p>}
          </>
        )}
      </DataState>
    </section>
    </>
  );
}

function ManualTransactionForm({ partyId, onSaved }) {
  const [form, setForm] = useState({ sourceType: 'OPENING', side: 'DEBIT', txnDate: localIsoDate(), dueDate: '', amount: '', description: '' });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const { submit: send, saving } = useIdempotentSubmit();
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    try {
      await send((options) => api.post(`/parties/${partyId}/transactions`,
        { ...form, dueDate: form.dueDate || null, amount: Number(form.amount) }, options));
      setForm({ ...form, amount: '', description: '' });
      setErrors({});
      onSaved();
    } catch (err) {
      setMessage(err.message);
      setErrors(Object.fromEntries((err.details ?? []).map((d) => [d.field, d.message])));
    }
  };

  return (
    <section className="card">
      <h2>Elle hareket (açılış / düzeltme)</h2>
      {message && <div className="alert">{message}</div>}
      <form className="form-grid" onSubmit={submit}>
        <Field label="Tür">
          <select value={form.sourceType} onChange={set('sourceType')}>
            <option value="OPENING">Açılış</option>
            <option value="ADJUSTMENT">Düzeltme</option>
          </select>
        </Field>
        <Field label="Yön">
          <select value={form.side} onChange={set('side')}>
            <option value="DEBIT">Borç (cari bize borçlanır)</option>
            <option value="CREDIT">Alacak (cari alacaklanır)</option>
          </select>
        </Field>
        <Field label="Tarih" required error={errors.txnDate}>
          <input type="date" value={form.txnDate} onChange={set('txnDate')} />
        </Field>
        <Field label="Vade" error={errors.dueDate}>
          <input type="date" value={form.dueDate} onChange={set('dueDate')} />
        </Field>
        <Field label="Tutar (TL)" required error={errors.amount}>
          <input type="number" min="0.01" step="0.01" value={form.amount} onChange={set('amount')} />
        </Field>
        <Field label="Açıklama" required error={errors.description} wide>
          <input value={form.description} onChange={set('description')} maxLength={500} />
        </Field>
        <div className="wide">
          <button type="submit" disabled={saving}>
            {saving ? 'Kaydediliyor…' : 'Hareketi kaydet'}
          </button>
        </div>
      </form>
    </section>
  );
}

export default function PartyDetailPage() {
  const { id } = useParams();
  const location = useLocation();
  const { hasRole } = useAuth();
  const [reloadKey, setReloadKey] = useState(0);
  const [mailKey, setMailKey] = useState(0);
  const [message, setMessage] = useState(null);
  const party = useApi(() => api.get(`/parties/${id}`), [id, reloadKey]);
  const reload = () => setReloadKey((k) => k + 1);

  const finance = hasRole('YONETICI') || hasRole('MUHASEBE');
  const editor = finance || hasRole('SATIS');
  const p = party.data;
  const salesCanEdit = p && (finance || p.partyRole === 'CUSTOMER');

  const action = async (path, okMessage) => {
    setMessage(null);
    try {
      const res = await api.post(`/parties/${id}/${path}`);
      setMessage(typeof okMessage === 'function' ? okMessage(res) : okMessage);
      reload();
    } catch (err) {
      setMessage(err.message);
    }
  };

  return (
    <DataState {...party}>
      {p && (
        <>
          <div className="page-head">
            <h1>
              {p.code} · {p.displayName} {!p.active && <span className="badge muted-badge">Pasif</span>}
            </h1>
            <div className="actions">
              <Link className="button" to={backToList('/cari', location)}>
                ‹ Liste
              </Link>
              {editor && (
                <button type="button" onClick={() => action('e-invoice-check', (r) => (r.registered ? `e-Fatura mükellefi: ${r.alias}` : 'e-Fatura mükellefi değil (e-Arşiv kesilir)'))}>
                  e-Fatura sorgula
                </button>
              )}
              {finance && (
                <button type="button" onClick={() => action(p.active ? 'deactivate' : 'activate', p.active ? 'Cari pasife alındı' : 'Cari aktifleştirildi')}>
                  {p.active ? 'Pasife al' : 'Aktifleştir'}
                </button>
              )}
              {editor && salesCanEdit && (
                <Link className="button primary" to={`/cari/${id}/duzenle`}>
                  Düzenle
                </Link>
              )}
            </div>
          </div>
          {message && <div className="info">{message}</div>}

          <div className="grid">
            <section className="card">
              <h2>Bilgiler</h2>
              <dl className="dl">
                <dt>Tür</dt>
                <dd>{PARTY_ROLES[p.partyRole]} · {LEGAL_TYPES[p.legalType]}</dd>
                <dt>{p.legalType === 'CORPORATE' ? 'VKN' : 'TCKN'}</dt>
                <dd>{p.taxId}</dd>
                <dt>Vergi dairesi</dt>
                <dd>{p.taxOffice ?? '—'}</dd>
                <dt>e-Fatura</dt>
                <dd>
                  {p.eInvoiceRegistered ? `Mükellef (${p.eInvoiceAlias})` : 'Mükellef değil / sorgulanmadı'}
                  {p.eInvoiceCheckedAt && <small className="muted"> · {new Date(p.eInvoiceCheckedAt).toLocaleString('tr-TR')}</small>}
                </dd>
                <dt>Vade</dt>
                <dd>{p.paymentTermDays} gün</dd>
                <dt>İletişim</dt>
                <dd>{[p.email, p.phone].filter(Boolean).join(' · ') || '—'}</dd>
              </dl>
            </section>
            {p.balance && <section className="card">
              <h2>Bakiye ve risk (TL)</h2>
              <dl className="dl">
                <dt>Vadesi geçmiş</dt>
                <dd className={Number(p.balance.overdue) > 0 ? 'debt' : ''}>{formatMoney(p.balance.overdue)}</dd>
                <dt>Çek/senet riski</dt>
                <dd>{formatMoney(p.balance.chequeRisk)}</dd>
                <dt>Bakiye</dt>
                <dd className={Number(p.balance.balance) > 0 ? 'debt' : ''}>
                  {formatMoney(p.balance.balance)} {Number(p.balance.balance) > 0 ? '(borçlu)' : Number(p.balance.balance) < 0 ? '(alacaklı)' : ''}{' '}
                  {editor && (finance || p.partyRole !== 'SUPPLIER') && <WhyLink to={`/iz/cari/${id}`} what="Bakiye" />}
                </dd>
                <dt>Risk limiti</dt>
                <dd>{p.balance.riskLimit == null ? 'Tanımsız' : formatMoney(p.balance.riskLimit)}</dd>
                <dt>Kullanılabilir risk</dt>
                <dd className={p.balance.riskExceeded ? 'debt' : ''}>
                  {p.balance.availableRisk == null ? '—' : formatMoney(p.balance.availableRisk)}
                  {p.balance.riskExceeded && ' · LİMİT AŞILDI'}
                </dd>
              </dl>
            </section>}
          </div>

          <div className="grid">
            <section className="card">
              <h2>Adresler</h2>
              {p.addresses.length === 0 && <p className="muted">Adres yok. Düzenle ekranından ekleyebilirsiniz.</p>}
              {p.addresses.map((a) => (
                <p key={a.id}>
                  <b>{a.addressType === 'BILLING' ? 'Fatura' : 'Sevk'}</b>
                  {a.isDefault && <span className="badge">Varsayılan</span>}
                  <br />
                  {a.addressLine}, {[a.district, a.city].filter(Boolean).join(' / ')} {a.postalCode}
                </p>
              ))}
            </section>
            <section className="card">
              <h2>İletişim kişileri</h2>
              {p.contacts.length === 0 && <p className="muted">Kişi yok. Düzenle ekranından ekleyebilirsiniz.</p>}
              {p.contacts.map((c) => (
                <p key={c.id}>
                  <b>{c.fullName}</b> {c.jobTitle && `· ${c.jobTitle}`}
                  <br />
                  <small className="muted">{[c.phone, c.email].filter(Boolean).join(' · ')}</small>
                </p>
              ))}
            </section>
          </div>

          {(finance || hasRole('SATIS')) && <PartyFinancePanel party={p} onChange={reload} />}
          {editor && (finance || p.partyRole !== 'SUPPLIER') && <Statement partyId={id} email={p.email} reloadKey={reloadKey} onSent={() => setMailKey((k) => k + 1)} />}
          {editor && <EmailHistory path={`/parties/${id}/emails`} reloadKey={mailKey} />}
          {finance && p.active && <ManualTransactionForm key={id} partyId={id} onSaved={reload} />}
        </>
      )}
    </DataState>
  );
}
