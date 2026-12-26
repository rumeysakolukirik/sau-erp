import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Pager from '../../components/Pager.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, CHEQUE_STATUSES, formatDate } from '../../utils/format.js';
import { totalsByCurrency } from '../../utils/money.js';

/** Çek/senet portföyü ve vade listesi; satırdan işlem (bankaya ver, tahsil, karşılıksız, iade, öde). */
export default function ChequesPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole('MUHASEBE');
  const [filters, setFilters] = useState({ direction: 'RECEIVED', status: '' });
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const [accountFor, setAccountFor] = useState({});
  const accounts = useApi(() => api.get('/treasury-accounts'));
  const params = { page, size: 50 };
  if (filters.direction) params.direction = filters.direction;
  if (filters.status) params.status = filters.status;
  const result = useApi((signal) => api.get('/cheques', params, { signal }), [page, filters.direction, filters.status, reload]);

  const act = async (c, action, needsAccount) => {
    setMessage(null);
    const accountId = accountFor[c.id];
    if (needsAccount && !accountId) {
      setMessage('Önce hesap seçin');
      return;
    }
    try {
      await api.post(`/cheques/${c.id}/${action}`, accountId ? { accountId: Number(accountId) } : {});
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
    }
  };

  const totals = totalsByCurrency(result.data?.items ?? []);

  return (
    <>
      <div className="page-head">
        <h1>Çek ve Senetler</h1>
        <div className="actions">
          {totals.map(([currency, total]) => (
            <span key={currency} className="badge">Listelenen toplam {formatAmount(total, currency)}</span>
          ))}
        </div>
      </div>
      <div className="filters card">
        <select value={filters.direction} onChange={(e) => { setPage(0); setFilters({ ...filters, direction: e.target.value }); }}>
          <option value="RECEIVED">Alınan (müşteri)</option>
          <option value="ISSUED">Verilen (kendi)</option>
          <option value="">Tümü</option>
        </select>
        <select value={filters.status} onChange={(e) => { setPage(0); setFilters({ ...filters, status: e.target.value }); }}>
          <option value="">Tüm durumlar</option>
          {Object.entries(CHEQUE_STATUSES).map(([k, v]) => (
            <option key={k} value={k}>{v}</option>
          ))}
        </select>
      </div>
      {message && <div className="alert">{message}</div>}
      <section className="card">
        <DataState {...result}>
          <table>
            <thead>
              <tr>
                <th>Seri no</th>
                <th>Cari</th>
                <th>Banka</th>
                <th>Vade</th>
                <th className="num">Tutar</th>
                <th>Durum</th>
                {canEdit && <th>İşlem</th>}
              </tr>
            </thead>
            <tbody>
              {result.data?.items.map((c) => (
                <tr key={c.id}>
                  <td>
                    {c.serialNo} <small className="muted">{c.kind === 'CHEQUE' ? 'Çek' : 'Senet'}</small>
                  </td>
                  <td>
                    <Link to={`/cari/${c.partyId}`}>{c.partyCode}</Link> · {c.partyName}
                    {c.currentHolderName && <small className="muted"> → {c.currentHolderName}</small>}
                  </td>
                  <td>{c.bankName ?? '—'} {c.accountCode && <small className="muted">({c.accountCode})</small>}</td>
                  <td className={c.daysToDue < 0 && ['PORTFOLIO', 'IN_BANK', 'ISSUED'].includes(c.status) ? 'debt' : ''}>
                    {formatDate(c.dueDate)} <small className="muted">({c.daysToDue} gün)</small>
                  </td>
                  <td className="num">{formatAmount(c.amount, c.currencyCode)}</td>
                  <td>{CHEQUE_STATUSES[c.status]}</td>
                  {canEdit && (
                    <td className="actions">
                      {['PORTFOLIO', 'ISSUED'].includes(c.status) && (
                        <select value={accountFor[c.id] ?? ''} onChange={(e) => setAccountFor({ ...accountFor, [c.id]: e.target.value })}>
                          <option value="">Hesap…</option>
                          {accounts.data?.filter((a) => a.active && a.currencyCode === c.currencyCode).map((a) => (
                            <option key={a.id} value={a.id}>{a.code}</option>
                          ))}
                        </select>
                      )}
                      {c.status === 'PORTFOLIO' && (
                        <>
                          <button type="button" className="link-button" onClick={() => act(c, 'deposit', true)}>Bankaya ver</button>
                          <button type="button" className="link-button" onClick={() => act(c, 'collect', true)}>Elden tahsil</button>
                        </>
                      )}
                      {c.status === 'IN_BANK' && (
                        <button type="button" className="link-button" onClick={() => act(c, 'collect', false)}>Tahsil edildi</button>
                      )}
                      {['PORTFOLIO', 'IN_BANK'].includes(c.status) && (
                        <button type="button" className="link-button danger" onClick={() => window.confirm('Karşılıksız işaretlensin mi? Cari yeniden borçlanacak.') && act(c, 'bounce', false)}>
                          Karşılıksız
                        </button>
                      )}
                      {c.status === 'BOUNCED' && (
                        <button type="button" className="link-button" onClick={() => act(c, 'return', false)}>İade et</button>
                      )}
                      {c.status === 'ISSUED' && (
                        <button type="button" className="link-button" onClick={() => act(c, 'pay', false)}>Ödendi</button>
                      )}
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
          {result.data && <Pager {...result.data} onChange={setPage} />}
        </DataState>
      </section>
    </>
  );
}
