import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useApi } from '../../hooks/useApi.js';
import { useVirtualRows } from '../../hooks/useVirtualRows.jsx';
import { formatDate, formatDateTime, formatMoney, formatQty, formatUnit } from '../../utils/format.js';
import { documentLink, explanation, lineType } from './trace.js';

const TITLES = { PARTY_BALANCE: 'Cari bakiye', STOCK: 'Stok miktarı', COST: 'Ortalama maliyet', MARGIN: 'Kâr' };

/** Türe göre ek sütunlar: [başlık, hücre]. Son iki sütun her türde etki ve yürüyen rakamdır. */
const DETAILS = {
  PARTY_BALANCE: [],
  STOCK: [],
  COST: [
    ['Birim maliyet', (l) => (l.detail.unitCost === undefined ? 'Bilinmiyor' : formatMoney(l.detail.unitCost))],
    ['Eldeki miktar', (l) => formatQty(l.detail.quantity)],
  ],
  MARGIN: [
    ['Miktar', (l) => formatQty(l.detail.quantity)],
    ['Satış', (l) => formatMoney(l.detail.net)],
    ['Maliyet', (l) => (l.detail.cost === undefined ? 'Bilinmiyor' : formatMoney(l.detail.cost))],
  ],
};
const EFFECT = {
  PARTY_BALANCE: ['Tutar', 'Bakiye'], STOCK: ['Miktar', 'Stok'], COST: ['Miktar', 'Ortalama maliyet'], MARGIN: ['Kâr', 'Toplam kâr'],
};

function Source({ line }) {
  const doc = documentLink(line.document);
  const approved = line.document?.approvedAt;
  return (
    <>
      {doc && (doc.to ? <Link to={doc.to}>{doc.label}</Link> : <span className="muted">{doc.label}</span>)}
      <div>{line.description}</div>
      <small className="muted">
        {approved && `Onaylayan: ${line.document.approvedBy ?? 'sistem'}, ${formatDateTime(approved)} · `}
        Kaydeden: {line.recordedBy ?? 'sistem'}, {formatDateTime(line.recordedAt)}
      </small>
    </>
  );
}

function Lines({ trace, format, amount }) {
  const details = DETAILS[trace.kind];
  const columns = 5 + details.length;
  const v = useVirtualRows(trace.lines.length, { rowHeight: 76 });
  return (
    <div {...v.scrollProps}>
      <table>
        <thead>
          <tr>
            <th>Tarih</th>
            <th>Tür</th>
            <th>Belge, onaylayan ve kaydeden</th>
            {details.map(([title]) => <th key={title} className="num">{title}</th>)}
            {EFFECT[trace.kind].map((title) => <th key={title} className="num">{title}</th>)}
          </tr>
        </thead>
        <tbody>
          {trace.earlierCount > 0 && (
            <tr className="muted">
              <td colSpan={columns - 1}>Daha eski {trace.earlierCount.toLocaleString('tr-TR')} hareket</td>
              <td className="num">{format(trace.earlierTotal)}</td>
            </tr>
          )}
          {v.pad('top', columns)}
          {trace.lines.slice(v.start, v.end).map((l) => (
            <tr key={l.id}>
              <td>{formatDate(l.date)}</td>
              <td>{lineType(trace.kind, l.type)}</td>
              <td><Source line={l} /></td>
              {details.map(([title, cell]) => <td key={title} className="num">{cell(l)}</td>)}
              <td className={`num ${Number(l.amount) < 0 ? 'debt' : ''}`}>{Number(l.amount) > 0 && '+'}{amount(l.amount)}</td>
              <td className="num"><b>{format(l.running)}</b></td>
            </tr>
          ))}
          {v.pad('bottom', columns)}
        </tbody>
      </table>
    </div>
  );
}

/** "Neden bu rakam?": ekrandaki rakamı oluşturan hareketler (IZ-01, IZ-02). path: API adresini üretir. */
export default function TracePage({ path }) {
  const params = useParams();
  const [query] = useSearchParams();
  const navigate = useNavigate();
  const url = path(params);
  const trace = useApi(() => api.get(url, Object.fromEntries(query)), [url, query.toString()]);
  const t = trace.data;
  const isStock = t?.kind === 'STOCK';
  const format = (v) => (isStock ? `${formatQty(v)} ${formatUnit(t.unit)}` : `${formatMoney(v)} ₺`);
  const amount = t?.kind === 'STOCK' || t?.kind === 'COST' ? formatQty : formatMoney;

  return (
    <>
      <div className="page-head">
        <h1>Neden bu rakam?</h1>
        <button type="button" onClick={() => navigate(-1)}>‹ Geri</button>
      </div>
      <DataState {...trace}>
        {t && (
          <>
            <section className="card">
              <p className="muted">{TITLES[t.kind]} · {t.title}</p>
              <p className="trace-figure">{format(t.displayed)}</p>
              <p>{explanation(t)}</p>
              {t.matches
                ? t.lines.length > 0 && <p className="ok-text">✓ Hareketler yeniden hesaplandı, sonuç ekrandaki rakama eşit.</p>
                : <div className="alert" role="alert">Hareketlerden hesaplanan rakam {format(t.total)}. Ekrandaki rakamla arasında fark var; yöneticinize bildirin.</div>}
            </section>
            {t.lines.length > 0 && <section className="card"><Lines trace={t} format={format} amount={amount} /></section>}
          </>
        )}
      </DataState>
    </>
  );
}
