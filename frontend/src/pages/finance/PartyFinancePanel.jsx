import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatDate, formatMoney } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';
import { parseMoney } from '../../utils/money.js';
import OpenInvoicesTable from './OpenInvoicesTable.jsx';

const RECON = { SENT: 'Gönderildi', CONFIRMED: 'Onaylandı', DISPUTED: 'İtiraz', DRAFT: 'Taslak' };

/** Cari detayında: açık faturalar, tahsilat/ödeme kısayolu ve mutabakat (FIN-05, CAR-09). */
export default function PartyFinancePanel({ party, onChange }) {
  const { hasRole } = useAuth();
  const finance = hasRole('MUHASEBE') || hasRole('YONETICI');
  const clerk = hasRole('MUHASEBE');
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const receivables = useApi((signal) => api.get(`/parties/${party.id}/open-invoices`, { direction: 'COLLECTION' }, { signal }), [party.id, reload]);
  const payables = useApi((signal) => (finance ? api.get(`/parties/${party.id}/open-invoices`, { direction: 'PAYMENT' }, { signal }) : Promise.resolve([])), [party.id, reload, finance]);
  const recons = useApi(() => (finance ? api.get(`/parties/${party.id}/reconciliations`) : Promise.resolve([])), [party.id, reload, finance]);

  const act = async (fn) => {
    setMessage(null);
    try {
      await fn();
      setReload((r) => r + 1);
      onChange?.();
    } catch (err) {
      setMessage(err.message);
    }
  };

  const respond = (r) => {
    const confirmed = window.confirm('Karşı taraf bakiyeyi ONAYLADI mı? (İptal: itiraz)');
    let counterpartyBalance = null;
    if (!confirmed) {
      const v = window.prompt('Karşı tarafın bildirdiği bakiye (TL)');
      if (v === null) return;
      counterpartyBalance = parseMoney(v);
      if (counterpartyBalance === null) {
        setMessage('Bakiye okunamadı, itiraz kaydedilmedi. Örnek yazım: 1.234,56');
        return;
      }
    }
    act(() => api.post(`/reconciliations/${r.id}/respond`, { confirmed, counterpartyBalance }));
  };

  return (
    <>
      {message && <div className="alert">{message}</div>}
      <section className="card">
        <div className="page-head">
          <h2>Açık alacak faturaları</h2>
          {clerk && party.active && (
            <div className="actions">
              <Link className="button primary" to={`/finans/fisler/yeni?direction=COLLECTION&partyId=${party.id}`}>Tahsilat al</Link>
              <Link className="button" to={`/finans/fisler/yeni?direction=PAYMENT&partyId=${party.id}`}>Ödeme yap</Link>
            </div>
          )}
        </div>
        <OpenInvoicesTable rows={receivables.data} />
      </section>
      {finance && payables.data?.length > 0 && (
        <section className="card">
          <h2>Açık borç faturaları</h2>
          <OpenInvoicesTable rows={payables.data} />
        </section>
      )}
      {finance && (
        <section className="card">
          <div className="page-head">
            <h2>Mutabakat</h2>
            {clerk && (
              <button type="button" onClick={() => {
                const d = window.prompt('Mutabakat tarihi (YYYY-AA-GG)', localIsoDate());
                if (d) act(() => api.post(`/parties/${party.id}/reconciliations`, { periodEnd: d }));
              }}>
                Mutabakat gönder
              </button>
            )}
          </div>
          {recons.data?.length === 0 ? <p className="muted">Mutabakat yok. Muhasebe dönem sonunda buradan gönderir.</p> : (
            <table>
              <thead>
                <tr><th>Tarih</th><th className="num">Bizim bakiye</th><th className="num">Karşı taraf</th><th className="num">Fark</th><th>Durum</th><th /></tr>
              </thead>
              <tbody>
                {recons.data?.map((r) => (
                  <tr key={r.id}>
                    <td>{formatDate(r.periodEnd)}</td>
                    <td className="num">{formatMoney(r.balance)}</td>
                    <td className="num">{r.counterpartyBalance === null || r.counterpartyBalance === undefined ? '—' : formatMoney(r.counterpartyBalance)}</td>
                    <td className={`num ${r.difference && Number(r.difference) !== 0 ? 'debt' : ''}`}>{r.difference === undefined || r.difference === null ? '' : formatMoney(r.difference)}</td>
                    <td>{RECON[r.status]}</td>
                    <td>{clerk && r.status === 'SENT' && <button type="button" className="link-button" onClick={() => respond(r)}>Yanıt gir</button>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>
      )}
    </>
  );
}
