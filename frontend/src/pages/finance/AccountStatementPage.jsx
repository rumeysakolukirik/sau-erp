import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { useIdempotentSubmit } from '../../hooks/useIdempotentSubmit.js';
import { useVirtualRows } from '../../hooks/useVirtualRows.jsx';
import { formatAmount, fieldErrors, formatDate, formatMoney, TREASURY_TYPES } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';

const monthStart = () => `${localIsoDate().slice(0, 8)}01`;

export default function AccountStatementPage() {
  const { id } = useParams();
  const { hasRole } = useAuth();
  const canEdit = hasRole('MUHASEBE');
  const [range, setRange] = useState({ from: monthStart(), to: localIsoDate() });
  const [applied, setApplied] = useState(range);
  const [reload, setReload] = useState(0);
  const st = useApi((signal) => api.get(`/treasury-accounts/${id}/statement`, applied, { signal }), [id, applied.from, applied.to, reload]);
  const v = useVirtualRows(st.data?.lines.length ?? 0);
  const accounts = useApi(() => api.get('/treasury-accounts'), [reload]);
  const [mv, setMv] = useState({ movementType: 'EXPENSE', movementDate: localIsoDate(), amount: '', description: '' });
  const [tr, setTr] = useState({ toAccountId: '', amount: '', description: '' });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const transfer = useIdempotentSubmit();

  const submit = async (send, reset) => {
    setMessage(null);
    try {
      await send();
      reset();
      setErrors({});
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  const account = accounts.data?.find((a) => String(a.id) === id);
  const others = (accounts.data ?? []).filter((a) => String(a.id) !== id && a.active && a.currencyCode === account?.currencyCode);

  return (
    <>
      <div className="page-head">
        <h1>
          {account ? `${account.code} · ${account.name}` : 'Hesap ekstresi'}{' '}
          {account && <span className="badge">{formatAmount(account.balance, account.currencyCode)}</span>}
        </h1>
        <Link className="button" to="/finans/hesaplar">
          ‹ Hesaplar
        </Link>
      </div>
      {message && <div className="alert">{message}</div>}
      {canEdit && (
        <div className="grid">
          <section className="card">
            <h2>Masraf / gelir / açılış</h2>
            <form className="form-grid" onSubmit={(e) => {
              e.preventDefault();
              submit(() => api.post(`/treasury-accounts/${id}/movements`, { ...mv, amount: Number(mv.amount) }),
                () => setMv({ ...mv, amount: '', description: '' }));
            }}>
              <Field label="Tür">
                <select value={mv.movementType} onChange={(e) => setMv({ ...mv, movementType: e.target.value })}>
                  <option value="EXPENSE">Masraf (çıkış)</option>
                  <option value="INCOME">Gelir (giriş)</option>
                  <option value="OPENING">Açılış (giriş)</option>
                </select>
              </Field>
              <Field label="Tarih">
                <input type="date" value={mv.movementDate} onChange={(e) => setMv({ ...mv, movementDate: e.target.value })} />
              </Field>
              <Field label="Tutar" error={errors.amount}>
                <input type="number" min="0.01" step="0.01" value={mv.amount} onChange={(e) => setMv({ ...mv, amount: e.target.value })} />
              </Field>
              <Field label="Açıklama" wide error={errors.description}>
                <input value={mv.description} onChange={(e) => setMv({ ...mv, description: e.target.value })} />
              </Field>
              <div className="wide">
                <button type="submit" className="primary">Kaydet</button>
              </div>
            </form>
          </section>
          <section className="card">
            <h2>Virman</h2>
            <form className="form-grid" onSubmit={(e) => {
              e.preventDefault();
              submit(() => transfer.submit((options) => api.post('/treasury-accounts/transfers', {
                fromAccountId: Number(id), toAccountId: Number(tr.toAccountId) || null, movementDate: localIsoDate(),
                amount: Number(tr.amount), description: tr.description || null,
              }, options)), () => setTr({ toAccountId: '', amount: '', description: '' }));
            }}>
              <Field label="Hedef hesap" error={errors.toAccountId}>
                <select value={tr.toAccountId} onChange={(e) => setTr({ ...tr, toAccountId: e.target.value })}>
                  <option value="">Seçiniz</option>
                  {others.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.code} · {a.name}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="Tutar">
                <input type="number" min="0.01" step="0.01" value={tr.amount} onChange={(e) => setTr({ ...tr, amount: e.target.value })} />
              </Field>
              <Field label="Açıklama" wide>
                <input value={tr.description} onChange={(e) => setTr({ ...tr, description: e.target.value })} />
              </Field>
              <div className="wide">
                <button type="submit" className="primary" disabled={transfer.saving}>{transfer.saving ? 'Aktarılıyor…' : 'Aktar'}</button>
              </div>
            </form>
          </section>
        </div>
      )}
      <section className="card">
        <div className="page-head">
          <h2>Ekstre</h2>
          <form className="filters" onSubmit={(e) => { e.preventDefault(); setApplied(range); }}>
            <input type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} />
            <input type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} />
            <button type="submit">Getir</button>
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
                  <th>Tür</th>
                  <th>Açıklama</th>
                  <th className="num">Giriş</th>
                  <th className="num">Çıkış</th>
                  <th className="num">Bakiye</th>
                </tr>
              </thead>
              <tbody>
                <tr className="muted">
                  <td colSpan={5}>Devreden bakiye</td>
                  <td className="num">{formatMoney(st.data.openingBalance)}</td>
                </tr>
                {v.pad('top', 6)}
                {st.data.lines.slice(v.start, v.end).map((l) => (
                  <tr key={l.id}>
                    <td>{formatDate(l.date)}</td>
                    <td>{TREASURY_TYPES[l.type]}</td>
                    <td>
                      {l.paymentId ? <Link to={`/finans/fisler/${l.paymentId}`}>{l.description}</Link> : l.description}
                    </td>
                    <td className="num">{Number(l.amountIn) ? formatMoney(l.amountIn) : ''}</td>
                    <td className="num">{Number(l.amountOut) ? formatMoney(l.amountOut) : ''}</td>
                    <td className="num">{formatMoney(l.balance)}</td>
                  </tr>
                ))}
                {v.pad('bottom', 6)}
              </tbody>
              <tfoot>
                <tr>
                  <th colSpan={3}>Toplam</th>
                  <th className="num">{formatMoney(st.data.totalIn)}</th>
                  <th className="num">{formatMoney(st.data.totalOut)}</th>
                  <th className="num">{formatMoney(st.data.closingBalance)}</th>
                </tr>
              </tfoot>
            </table>
            </div>
            {v.enabled && <p className="virtual-note">{st.data.lines.length.toLocaleString('tr-TR')} hareket — yalnızca görünen satırlar çiziliyor.</p>}
            </>
          )}
        </DataState>
      </section>
    </>
  );
}
