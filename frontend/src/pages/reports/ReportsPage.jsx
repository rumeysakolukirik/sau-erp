import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import WhyLink from '../../components/WhyLink.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatDate, formatMoney } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';

const today = new Date();
const firstOfMonth = localIsoDate(new Date(today.getFullYear(), today.getMonth(), 1));

const STATUS = {
  DRAFT: 'Taslak', APPROVED: 'Onaylı', SENT: 'Gönderildi', DELIVERED: 'Teslim edildi', ACCEPTED: 'Kabul edildi',
  REJECTED: 'Reddedildi', CANCELLED: 'İptal', ERROR: 'Hata',
};
const KIND = { E_INVOICE: 'e-Fatura', E_ARCHIVE: 'e-Arşiv', '-': 'Belirlenmedi' };

function AmountTable({ rows, groupBy }) {
  const total = (k) => rows.reduce((s, r) => s + Number(r[k]), 0);
  const head = { party: 'Cari', product: 'Ürün / hizmet', month: 'Ay' }[groupBy];
  return (
    <table>
      <thead>
        <tr>
          <th>{head}</th>
          <th className="num">Fatura</th>
          <th className="num">Matrah</th>
          <th className="num">KDV</th>
          <th className="num">Tevkifat</th>
          <th className="num">Toplam</th>
        </tr>
      </thead>
      <tbody>
        {rows.length === 0 && <tr><td colSpan={6} className="muted">Bu aralıkta kayıt yok</td></tr>}
        {rows.map((r) => (
          <tr key={`${r.key}-${r.label}`}>
            <td>{groupBy === 'month' ? r.key : `${r.key} · ${r.label}`}</td>
            <td className="num">{r.invoiceCount}</td>
            <td className="num">{formatMoney(r.netAmount)}</td>
            <td className="num">{formatMoney(r.vatAmount)}</td>
            <td className="num">{Number(r.withholdingAmount) ? formatMoney(r.withholdingAmount) : ''}</td>
            <td className="num"><b>{formatMoney(r.totalAmount)}</b></td>
          </tr>
        ))}
      </tbody>
      {rows.length > 0 && (
        <tfoot>
          <tr>
            <th>Toplam</th>
            <th />
            <th className="num">{formatMoney(total('netAmount'))}</th>
            <th className="num">{formatMoney(total('vatAmount'))}</th>
            <th className="num">{formatMoney(total('withholdingAmount'))}</th>
            <th className="num">{formatMoney(total('totalAmount'))}</th>
          </tr>
        </tfoot>
      )}
    </table>
  );
}

function AmountReport({ path, range, onError }) {
  const [groupBy, setGroupBy] = useState('party');
  const rows = useApi((signal) => api.get(path, { ...range, groupBy }, { signal }), [path, range.from, range.to, groupBy]);
  return (
    <section className="card">
      <div className="page-head">
        <div className="filters">
          <select value={groupBy} onChange={(e) => setGroupBy(e.target.value)}>
            <option value="party">Cari bazında</option>
            <option value="product">Ürün bazında</option>
            <option value="month">Ay bazında</option>
          </select>
        </div>
        <button type="button" onClick={() => api.download(`${path}/export`, { ...range, groupBy }).catch(onError)}>
          Excel'e aktar (CSV)
        </button>
      </div>
      <DataState {...rows}>{rows.data && <AmountTable rows={rows.data} groupBy={groupBy} />}</DataState>
    </section>
  );
}

function VatReport({ range, onError }) {
  const vat = useApi((signal) => api.get('/reports/vat', range, { signal }), [range.from, range.to]);
  const v = vat.data;
  return (
    <section className="card">
      <div className="page-head">
        <p className="muted">Hesaplanan (satış) ve indirilecek (alış) KDV, oran bazında. İadeler eksi yönde dahildir.</p>
        <button type="button" onClick={() => api.download('/reports/vat/export', range).catch(onError)}>Excel'e aktar (CSV)</button>
      </div>
      <DataState {...vat}>
        {v && (
          <table>
            <thead>
              <tr>
                <th>KDV oranı</th>
                <th className="num">Satış matrahı</th>
                <th className="num">Hesaplanan KDV</th>
                <th className="num">Alış matrahı</th>
                <th className="num">İndirilecek KDV</th>
              </tr>
            </thead>
            <tbody>
              {v.rates.map((r) => (
                <tr key={r.rate}>
                  <td>%{r.rate}</td>
                  <td className="num">{formatMoney(r.salesBase)}</td>
                  <td className="num">{formatMoney(r.salesVat)}</td>
                  <td className="num">{formatMoney(r.purchaseBase)}</td>
                  <td className="num">{formatMoney(r.purchaseVat)}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr><th>Toplam</th><th /><th className="num">{formatMoney(v.salesVat)}</th><th /><th className="num">{formatMoney(v.purchaseVat)}</th></tr>
              <tr><td colSpan={2}>Satış tevkifatı (alıcı beyan eder)</td><td className="num">−{formatMoney(v.salesWithholding)}</td><td colSpan={2} /></tr>
              <tr><td colSpan={4}>Alış tevkifatı (2 no.lu KDV beyannamesi)</td><td className="num">{formatMoney(v.purchaseWithholding)}</td></tr>
              <tr>
                <th colSpan={2}>{Number(v.netVatPayable) >= 0 ? 'Ödenecek KDV' : 'Devreden KDV'}</th>
                <th className="num">{formatMoney(Math.abs(Number(v.netVatPayable)))}</th>
                <th colSpan={2} />
              </tr>
            </tfoot>
          </table>
        )}
      </DataState>
    </section>
  );
}

const MARGIN_LINKS = { invoice: '/faturalar/', product: '/stok/urunler/', party: '/cari/' };

/** Kâr marjı (MAL-02). En düşük kâr üstte: önce sorunlu satışlar görünsün. */
function MarginReport({ range }) {
  const [groupBy, setGroupBy] = useState('product');
  const rows = useApi((signal) => api.get('/reports/margins', { ...range, groupBy }, { signal }), [range.from, range.to, groupBy]);
  const total = (k) => rows.data.reduce((s, r) => s + Number(r[k]), 0);
  return (
    <section className="card">
      <div className="page-head">
        <select value={groupBy} onChange={(e) => setGroupBy(e.target.value)} aria-label="Gruplama">
          <option value="product">Ürün bazında</option>
          <option value="party">Müşteri bazında</option>
          <option value="invoice">Fatura bazında</option>
        </select>
        <p className="muted">KDV hariç, TL. İadeler düşülür. Maliyeti bilinmeyen satışlar kâra katılmaz.</p>
      </div>
      <DataState {...rows}>
        {rows.data && (
          <table>
            <thead>
              <tr>
                <th>{{ product: 'Ürün / hizmet', party: 'Müşteri', invoice: 'Fatura' }[groupBy]}</th>
                <th className="num">Satış</th>
                <th className="num">Maliyet</th>
                <th className="num">Kâr</th>
                <th className="num">Marj</th>
                <th className="num">Maliyeti bilinmeyen satış</th>
              </tr>
            </thead>
            <tbody>
              {rows.data.length === 0 && <tr><td colSpan={6} className="muted">Bu aralıkta kayıt yok</td></tr>}
              {rows.data.map((r) => (
                <tr key={`${r.key}-${r.label}`}>
                  <td>{r.id ? <Link to={MARGIN_LINKS[groupBy] + r.id}>{r.key}</Link> : r.key} · {r.label}</td>
                  <td className="num">{formatMoney(r.netAmount)}</td>
                  <td className="num">{formatMoney(r.costAmount)}</td>
                  <td className={`num ${Number(r.profit) < 0 ? 'debt' : ''}`}><b>{formatMoney(r.profit)}</b>{r.id && <> <WhyLink to={`/iz/kar/${groupBy}/${r.id}?from=${range.from}&to=${range.to}`} what={r.key} /></>}</td>
                  <td className="num">{r.marginPercent === undefined ? '—' : `%${Number(r.marginPercent).toLocaleString('tr-TR')}`}</td>
                  <td className="num">{Number(r.unknownCostNet) ? formatMoney(r.unknownCostNet) : ''}</td>
                </tr>
              ))}
            </tbody>
            {rows.data.length > 0 && (
              <tfoot>
                <tr>
                  <th>Toplam</th>
                  <th className="num">{formatMoney(total('netAmount'))}</th>
                  <th className="num">{formatMoney(total('costAmount'))}</th>
                  <th className="num">{formatMoney(total('profit'))}</th>
                  <th />
                  <th className="num">{formatMoney(total('unknownCostNet'))}</th>
                </tr>
              </tfoot>
            )}
          </table>
        )}
      </DataState>
    </section>
  );
}

function EInvoiceReport({ range }) {
  const r = useApi((signal) => api.get('/reports/einvoice-status', range, { signal }), [range.from, range.to]);
  return (
    <DataState {...r}>
      {r.data && (
        <>
          <section className="card">
            <h2>Belge türü ve durum</h2>
            <table>
              <thead><tr><th>Belge</th><th>Durum</th><th className="num">Adet</th><th className="num">Tutar (TL)</th></tr></thead>
              <tbody>
                {r.data.counts.map((c) => (
                  <tr key={`${c.documentKind}-${c.status}`}>
                    <td>{KIND[c.documentKind] ?? c.documentKind}</td>
                    <td>{STATUS[c.status] ?? c.status}</td>
                    <td className="num">{c.count}</td>
                    <td className="num">{formatMoney(c.total)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </section>
          <section className="card">
            <h2>İlgilenilmesi gerekenler ({r.data.attention.length})</h2>
            {r.data.attention.length === 0 ? <p className="ok-text">Bekleyen veya hatalı belge yok.</p> : (
              <table>
                <thead><tr><th>Fatura</th><th>Cari</th><th>Tarih</th><th>Durum</th><th>Ne yapılmalı</th></tr></thead>
                <tbody>
                  {r.data.attention.map((a) => (
                    <tr key={a.invoiceId}>
                      <td><Link to={`/faturalar/${a.invoiceId}`}>{a.invoiceNo}</Link></td>
                      <td>{a.partyName}</td>
                      <td>{formatDate(a.issueDate)}</td>
                      <td>{STATUS[a.status] ?? a.status}</td>
                      <td className={a.status === 'ERROR' ? 'debt' : ''}>{a.reason}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        </>
      )}
    </DataState>
  );
}

/** Raporlar (RAP-04, 05, 10, 12, 13). Satış rolü yalnızca satış raporunu görür. */
export default function ReportsPage() {
  const { hasRole } = useAuth();
  const finance = hasRole('MUHASEBE') || hasRole('YONETICI');
  const tabs = [
    ['sales', 'Satış'],
    ...(finance ? [['purchases', 'Alış'], ['margins', 'Kârlılık'], ['vat', 'KDV özeti'], ['einvoice', 'e-Fatura durumu']] : []),
  ];
  const [tab, setTab] = useState('sales');
  const [from, setFrom] = useState(firstOfMonth);
  const [to, setTo] = useState(localIsoDate(today));
  const [error, setError] = useState(null);
  const range = { from, to };

  return (
    <>
      <div className="page-head">
        <h1>Raporlar</h1>
        <div className="filters">
          <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} aria-label="Başlangıç" />
          <input type="date" value={to} onChange={(e) => setTo(e.target.value)} aria-label="Bitiş" />
          {finance && (
            <button type="button" className="primary" title="Faturalar, tahsilat/ödeme, KDV özeti ve cari bakiyeler (ZIP)"
              onClick={() => api.download('/reports/accountant-export', range).catch(setError)}>
              Mali müşavir paketi
            </button>
          )}
        </div>
      </div>
      {error && <div className="alert">{error.message}</div>}
      <div className="tabs">
        {tabs.map(([k, l]) => (
          <button key={k} type="button" className={tab === k ? 'active' : ''} onClick={() => setTab(k)}>{l}</button>
        ))}
      </div>
      {tab === 'sales' && <AmountReport path="/reports/sales" range={range} onError={setError} />}
      {tab === 'purchases' && <AmountReport path="/reports/purchases" range={range} onError={setError} />}
      {tab === 'margins' && <MarginReport range={range} />}
      {tab === 'vat' && <VatReport range={range} onError={setError} />}
      {tab === 'einvoice' && <EInvoiceReport range={range} />}
    </>
  );
}
