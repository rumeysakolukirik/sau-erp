import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, ACCOUNT_TYPES, fieldErrors, formatMoney } from '../../utils/format.js';

const EMPTY = { code: '', name: '', accountType: 'CASH', currencyCode: 'TRY', bankName: '', branchName: '', iban: '' };

export default function AccountsPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole('MUHASEBE');
  const [reload, setReload] = useState(0);
  const list = useApi(() => api.get('/treasury-accounts'), [reload]);
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const save = async (e) => {
    e.preventDefault();
    setMessage(null);
    try {
      await api.post('/treasury-accounts', {
        ...form,
        bankName: form.bankName || null,
        branchName: form.branchName || null,
        iban: form.iban || null,
      });
      setForm(EMPTY);
      setErrors({});
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  const totals = {};
  (list.data ?? []).forEach((a) => {
    totals[a.currencyCode] = (totals[a.currencyCode] ?? 0) + Number(a.balance);
  });

  return (
    <>
      <div className="page-head">
        <h1>Kasa ve Banka</h1>
        <div className="actions">
          {Object.entries(totals).map(([c, v]) => (
            <span key={c} className="badge">
              Toplam {formatMoney(v)} {c}
            </span>
          ))}
        </div>
      </div>
      {canEdit && (
        <section className="card">
          <h2>Yeni hesap</h2>
          {message && <div className="alert">{message}</div>}
          <form className="form-grid" onSubmit={save}>
            <Field label="Tür" required>
              <select value={form.accountType} onChange={set('accountType')}>
                <option value="CASH">Kasa</option>
                <option value="BANK">Banka</option>
              </select>
            </Field>
            <Field label="Kod" required error={errors.code}>
              <input value={form.code} onChange={set('code')} maxLength={20} />
            </Field>
            <Field label="Ad" required error={errors.name}>
              <input value={form.name} onChange={set('name')} maxLength={100} />
            </Field>
            <Field label="Para birimi" error={errors.currencyCode}>
              <select value={form.currencyCode} onChange={set('currencyCode')}>
                <option>TRY</option>
                <option>USD</option>
                <option>EUR</option>
              </select>
            </Field>
            {form.accountType === 'BANK' && (
              <>
                <Field label="Banka" required error={errors.bankName}>
                  <input value={form.bankName} onChange={set('bankName')} />
                </Field>
                <Field label="Şube" error={errors.branchName}>
                  <input value={form.branchName} onChange={set('branchName')} />
                </Field>
                <Field label="IBAN" required error={errors.iban} wide>
                  <input value={form.iban} onChange={set('iban')} placeholder="TR00 0000 0000 0000 0000 0000 00" />
                </Field>
              </>
            )}
            <div className="wide">
              <button type="submit" className="primary">
                Ekle
              </button>
            </div>
          </form>
        </section>
      )}
      <section className="card">
        <DataState {...list}>
          <table>
            <thead>
              <tr>
                <th>Kod</th>
                <th>Ad</th>
                <th>Tür</th>
                <th>Banka / IBAN</th>
                <th className="num">Bakiye</th>
              </tr>
            </thead>
            <tbody>
              {list.data?.map((a) => (
                <tr key={a.id} className={a.active ? '' : 'inactive'}>
                  <td>
                    <Link to={`/finans/hesaplar/${a.id}`}>{a.code}</Link>
                  </td>
                  <td>{a.name}</td>
                  <td>{ACCOUNT_TYPES[a.accountType]}</td>
                  <td>{a.accountType === 'BANK' ? `${a.bankName} · ${a.iban}` : '—'}</td>
                  <td className={`num ${Number(a.balance) < 0 ? 'debt' : ''}`}>
                    {formatAmount(a.balance, a.currencyCode)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </DataState>
      </section>
    </>
  );
}
