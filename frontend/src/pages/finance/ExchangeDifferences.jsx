import { useState } from 'react';
import { Link } from 'react-router-dom';
import { formatAmount, formatDateTime, formatQty } from '../../utils/format.js';

const DECISIONS = { PENDING: 'Karar bekliyor', INVOICE: 'Fatura gerekiyor', NO_INVOICE: 'Fatura gerekmiyor' };

/** Kur farkı (BR-27): fark otomatik hesaplanır, kur farkı faturasına muhasebe karar verir. */
export default function ExchangeDifferences({ rows, currency, canDecide, onDecide }) {
  const [notes, setNotes] = useState({});
  return (
    <section className="card">
      <h2>Kur farkı</h2>
      <p className="muted">
        Fatura ile fişin kuru farklı olduğu için oluşan TL fark. Cariye ayrı satır olarak yazılır.
      </p>
      <table>
        <thead>
          <tr>
            <th>Fatura</th>
            <th className="num">Kapanan</th>
            <th className="num">Fatura kuru</th>
            <th className="num">Fiş kuru</th>
            <th className="num">Fark</th>
            <th>Karar</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((d) => {
            const gain = Number(d.differenceTry) > 0;
            const note = (notes[d.id] ?? '').trim();
            return (
              <tr key={d.id}>
                <td><Link to={`/faturalar/${d.invoiceId}`}>{d.invoiceNo}</Link></td>
                <td className="num">{formatAmount(d.amount, currency)}</td>
                <td className="num">{formatQty(d.invoiceRate)}</td>
                <td className="num">{formatQty(d.paymentRate)}</td>
                <td className="num">
                  <b>{formatAmount(Math.abs(Number(d.differenceTry)), 'TRY')}</b>
                  <br /><small className="muted">{gain ? 'lehimize' : 'aleyhimize'}</small>
                </td>
                <td>
                  {d.decision === 'PENDING' && canDecide ? (
                    <>
                      <input aria-label={`${d.invoiceNo} kur farkı notu`} placeholder="Gerekçe veya not" maxLength={300}
                        value={notes[d.id] ?? ''} onChange={(e) => setNotes({ ...notes, [d.id]: e.target.value })} />
                      <div className="actions">
                        <button type="button" onClick={() => onDecide(d.id, { invoiceNeeded: true, note })}>Fatura gerekiyor</button>
                        <button type="button" disabled={!note} title={note ? undefined : 'Önce gerekçe yazın'}
                          onClick={() => onDecide(d.id, { invoiceNeeded: false, note })}>
                          Fatura gerekmiyor
                        </button>
                      </div>
                    </>
                  ) : (
                    <>
                      <span className="badge">{DECISIONS[d.decision]}</span>
                      {d.note && <div>{d.note}</div>}
                      {d.decidedAt && <small className="muted">{d.decidedBy} · {formatDateTime(d.decidedAt)}</small>}
                      {d.decision === 'INVOICE' && (
                        <div><small className="muted">
                          {gain ? 'Kur farkı faturasını siz kesersiniz.' : 'Kur farkı faturasını karşı taraf keser.'} Cari, fatura girilince kapanır.
                        </small></div>
                      )}
                    </>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}
