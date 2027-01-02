import { useEffect, useMemo, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import EmailHistory from '../../components/EmailHistory.jsx';
import SendEmailForm from '../../components/SendEmailForm.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import {
  formatAmount,
  formatUnit,
  DOCUMENT_KINDS, formatDate, formatMoney, formatQty, INVOICE_STATUSES, INVOICE_TYPES, PROFILES,
} from '../../utils/format.js';
import { backToList } from '../../utils/listUrl.js';
import { buildReturnLines, fullReturnQuantities, localIsoDate, returnPreview } from '../../utils/returnDraft.js';
import { toast } from '../../utils/toast.js';

function ReturnForm({ invoice, onDone }) {
  const navigate = useNavigate();
  const [qty, setQty] = useState({});
  const [date, setDate] = useState(localIsoDate());
  const [message, setMessage] = useState(null);
  const [saving, setSaving] = useState(false);

  const check = useMemo(() => buildReturnLines(invoice.lines, qty), [invoice.lines, qty]);
  const preview = useMemo(() => returnPreview(invoice.lines, qty), [invoice.lines, qty]);
  const hasErrors = Object.keys(check.errors).length > 0;

  const submit = async (e) => {
    e.preventDefault();
    if (hasErrors) return;
    if (check.empty) {
      setMessage('En az bir kalem için iade miktarı giriniz');
      return;
    }
    setSaving(true);
    try {
      const ret = await api.post(`/invoices/${invoice.id}/returns`, { issueDate: date, lines: check.lines });
      navigate(`/faturalar/${ret.id}`);
    } catch (err) {
      setMessage([err.message, ...(err.details ?? []).map((d) => d.message)].join(' · '));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section className="card" aria-labelledby="return-form-title">
      <div className="page-head">
        <h2 id="return-form-title">İade faturası oluştur</h2>
        <div className="actions">
          <button type="button" className="link-button" onClick={() => setQty(fullReturnQuantities(invoice.lines))}>
            Tümünü iade et
          </button>
          <button type="button" className="link-button" onClick={onDone}>
            Kapat
          </button>
        </div>
      </div>
      {message && (
        <div className="alert" role="alert">
          {message}
        </div>
      )}
      <form onSubmit={submit} noValidate>
        <table>
          <thead>
            <tr>
              <th>Kalem</th>
              <th className="num">Faturadaki</th>
              <th className="num">İade miktarı</th>
            </tr>
          </thead>
          <tbody>
            {invoice.lines.map((l) => (
              <tr key={l.id}>
                <td>{l.description}</td>
                <td className="num">
                  {formatQty(l.quantity)} {formatUnit(l.unitCode)}
                </td>
                <td className="num">
                  <input
                    type="number"
                    min="0"
                    max={l.quantity}
                    step="0.0001"
                    aria-label={`${l.description} iade miktarı`}
                    aria-invalid={check.errors[l.id] ? 'true' : undefined}
                    aria-describedby={check.errors[l.id] ? `return-err-${l.id}` : undefined}
                    value={qty[l.id] ?? ''}
                    onChange={(e) => {
                      setMessage(null);
                      setQty({ ...qty, [l.id]: e.target.value });
                    }}
                  />
                  {check.errors[l.id] && (
                    <div id={`return-err-${l.id}`} className="field-error">
                      {check.errors[l.id]}
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {!check.empty && (
          <dl className="dl totals" aria-live="polite" style={{ marginTop: '.75rem' }}>
            <dt>Matrah</dt>
            <dd className="num">{formatMoney(preview.net)}</dd>
            <dt>KDV</dt>
            <dd className="num">{formatMoney(preview.vat)}</dd>
            {preview.withholding > 0 && (
              <>
                <dt>Tevkifat</dt>
                <dd className="num">−{formatMoney(preview.withholding)}</dd>
              </>
            )}
            <dt>
              <b>Tahmini iade tutarı</b>
            </dt>
            <dd className="num">
              <b>
                {formatAmount(preview.payable, invoice.currencyCode)}
              </b>
            </dd>
          </dl>
        )}
        <div className="actions" style={{ marginTop: '.75rem' }}>
          <input type="date" aria-label="İade tarihi" value={date} onChange={(e) => setDate(e.target.value)} />
          <button type="submit" className="primary" disabled={saving || hasErrors}>
            {saving ? 'Oluşturuluyor…' : 'İade taslağı oluştur'}
          </button>
        </div>
      </form>
    </section>
  );
}

/** Maliyet altı satış uyarısı (MAL-03). Satış rolüne sunucu tutar göndermez. */
function CostWarning({ check, draft }) {
  if (!check?.belowCost) return null;
  return (
    <div className="notice" role="status">
      <b>{draft ? 'Bu fatura maliyetin altında satış içeriyor.' : 'Bu faturada maliyetin altında satış var.'}</b>
      {check.totalDifferenceTry !== undefined && ` Toplam fark ${formatMoney(check.totalDifferenceTry)} ₺.`}
      <ul>
        {check.lines.map((l) => (
          <li key={l.lineNo}>
            {l.description}
            {l.kind && `: satış ${formatMoney(l.unitPriceTry)} ₺, ${l.kind === 'BELOW_AVERAGE'
              ? `ortalama maliyet ${formatMoney(l.averageCost)} ₺` : `son alış ${formatMoney(l.lastPurchasePrice)} ₺ (yerine koyma zararı)`}, fark ${formatMoney(l.differenceTry)} ₺`}
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Onay notundaki belge türü ve senaryo kodlarını adıyla yazar. */
const readableNote = (note) => {
  const [kind, profile] = note.split(' / ');
  return DOCUMENT_KINDS[kind] && PROFILES[profile] ? `${DOCUMENT_KINDS[kind]} · ${PROFILES[profile]} senaryo` : note;
};

const SUBMISSION = { SUCCESS: 'Başarılı', FAILED: 'Hata', PENDING: 'Yanıt bekleniyor' };
const WATCH_MS = 10_000;

/** Tamamlanınca kısa bildirim çıkan işlemler. Gönderimin sonucu durum rozetinde ve tarihçede görünür. */
const DONE = { approve: 'Fatura onaylandı', cancel: 'Fatura iptal edildi', dispute: 'Fatura itirazlı olarak işaretlendi' };

export default function InvoiceDetailPage() {
  const { id } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const { hasRole } = useAuth();
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const [ubl, setUbl] = useState(null);
  const [showReturn, setShowReturn] = useState(false);
  const [mailTo, setMailTo] = useState(null);   // null: form kapalı
  const invoice = useApi(() => api.get(`/invoices/${id}`), [id, reload]);
  const costCheck = useApi(() => api.get(`/invoices/${id}/cost-check`), [id, reload]);
  const inv = invoice.data;

  const drafter = hasRole('SATIS') || hasRole('MUHASEBE');
  const approver = hasRole('MUHASEBE') || hasRole('YONETICI');
  const awaiting = inv?.submissions.at(-1)?.status === 'PENDING';
  const moving = awaiting || inv?.status === 'SENT';

  // Yoldaki faturanın durumu sunucuda kendiliğinden ilerler; değişince sayfa yenilenir
  useEffect(() => {
    if (!moving) return undefined;
    const progress = (i) => `${i.status} ${i.submissions.map((s) => s.status).join(' ')}`;
    const timer = setInterval(() => {
      api.get(`/invoices/${id}`)
        .then((next) => progress(next) !== progress(inv) && setReload((r) => r + 1))
        .catch(() => {}); // bağlantı kesikse sonraki turda yeniden bakılır
    }, WATCH_MS);
    return () => clearInterval(timer);
  }, [moving, id, inv]);
  const valid = inv && !['DRAFT', 'CANCELLED', 'REJECTED'].includes(inv.status);

  const run = async (path, { confirmText, body } = {}) => {
    if (confirmText && !window.confirm(confirmText)) return;
    setMessage(null);
    try {
      await api.post(`/invoices/${id}/${path}`, body);
      if (DONE[path]) toast(DONE[path]);
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
    }
  };

  const remove = async () => {
    if (!window.confirm('Taslak silinsin mi?')) return;
    try {
      await api.delete(`/invoices/${id}`);
      toast('Fatura taslağı silindi');
      navigate(backToList('/faturalar', location));
    } catch (err) {
      setMessage(err.message);
    }
  };

  const reject = () => {
    const reason = window.prompt('Ret gerekçesi');
    if (reason) run('receiver-response', { body: { accepted: false, reason } });
  };

  const dispute = () => {
    const note = window.prompt('Müşterinin itirazı (bu faturaya vade hatırlatması gönderilmez)');
    if (note && note.trim()) run('dispute', { body: { note } });
  };

  const resolveDispute = async () => {
    try {
      await api.delete(`/invoices/${id}/dispute`);
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
    }
  };

  const openMailForm = async () => {
    const party = await api.get(`/parties/${inv.partyId}`).catch(() => null);
    setMailTo(party?.email ?? '');
  };

  const showUbl = async () => {
    try {
      setUbl(await api.getText(`/invoices/${id}/ubl`));
    } catch (err) {
      setMessage(err.message);
    }
  };

  return (
    <DataState {...invoice}>
      {inv && (
        <>
          <div className="page-head">
            <h1>
              {inv.invoiceNo ?? 'Fatura taslağı'}{' '}
              <span className={`badge inv-${inv.status.toLowerCase()}`}>{INVOICE_STATUSES[inv.status]}</span>
            </h1>
            <div className="actions">
              <Link className="button" to={backToList('/faturalar', location)}>
                ‹ Liste
              </Link>
              {inv.status === 'DRAFT' && drafter && inv.invoiceType !== 'IADE' && (
                <Link className="button" to={`/faturalar/${id}/duzenle`}>
                  Düzenle
                </Link>
              )}
              {inv.status === 'DRAFT' && drafter && (
                <button type="button" onClick={remove}>
                  Sil
                </button>
              )}
              {inv.status === 'DRAFT' && approver && (
                <button type="button" className="primary" onClick={() => run('approve', {
                  confirmText: 'Fatura onaylanacak: numara verilecek, stok ve cari hareketleri oluşacak. Devam edilsin mi?',
                })}>
                  Onayla
                </button>
              )}
              {(inv.status === 'APPROVED' || inv.status === 'ERROR') && !awaiting && approver && (
                <button type="button" className="primary" onClick={() => run('send')}>
                  {inv.status === 'ERROR' ? 'Yeniden gönder' : 'Entegratöre gönder'}
                </button>
              )}
              {(inv.status === 'SENT' || awaiting) && (
                <button type="button" onClick={() => run('refresh-status')}>
                  Durumu sorgula
                </button>
              )}
              {inv.status === 'DELIVERED' && inv.profile === 'TICARIFATURA' && approver && (
                <>
                  <button type="button" onClick={() => run('receiver-response', { body: { accepted: true } })}>
                    Alıcı kabul etti
                  </button>
                  <button type="button" onClick={reject}>
                    Alıcı reddetti
                  </button>
                </>
              )}
              {inv.invoiceNo && (
                <button type="button" onClick={() => api.openBlob(`/invoices/${id}/pdf`).catch((e) => setMessage(e.message))}>
                  PDF
                </button>
              )}
              {valid && (
                <button type="button" onClick={openMailForm}>
                  E-posta gönder
                </button>
              )}
              {valid && inv.invoiceType !== 'IADE' && approver && (
                <button type="button" onClick={inv.disputedAt ? resolveDispute : dispute}>
                  {inv.disputedAt ? 'İtirazı kaldır' : 'İtirazlı işaretle'}
                </button>
              )}
              {inv.ettn && (
                <button type="button" onClick={showUbl}>
                  UBL XML
                </button>
              )}
              {['APPROVED', 'SENT', 'DELIVERED', 'ACCEPTED'].includes(inv.status) && inv.invoiceType !== 'IADE' && drafter && (
                <button type="button" onClick={() => setShowReturn(true)}>
                  İade oluştur
                </button>
              )}
              {!['CANCELLED', 'REJECTED'].includes(inv.status) && !awaiting && approver && (
                <button type="button" onClick={() => run(`cancel`, { confirmText: 'Fatura iptal edilecek; onaylıysa stok ve cari hareketleri ters kayıtla geri alınacak. Devam edilsin mi?' })}>
                  İptal et
                </button>
              )}
            </div>
          </div>
          {message && <div className="alert">{message}</div>}
          {awaiting && (
            <div className="info waiting" role="status">
              Entegratörden henüz yanıt gelmedi. Faturanın ulaşıp ulaşmadığı kendiliğinden sorgulanıyor; ulaşmadıysa yeniden
              gönderilecek. Bir şey yapmanız gerekmez.
            </div>
          )}
          <CostWarning check={costCheck.data} draft={inv.status === 'DRAFT'} />
          {inv.disputedAt && <div className="alert">İtirazlı fatura: {inv.disputeNote}. Vade hatırlatması gönderilmez.</div>}
          {mailTo !== null && (
            <SendEmailForm title="Faturayı PDF ekiyle gönder" defaultTo={mailTo} onClose={() => setMailTo(null)}
              onSend={async (body) => {
                await api.post(`/invoices/${id}/email`, body);
                setMailTo(null);
                setReload((r) => r + 1);
              }} />
          )}
          {showReturn && <ReturnForm invoice={inv} onDone={() => setShowReturn(false)} />}

          <div className="grid">
            <section className="card">
              <dl className="dl">
                <dt>Müşteri</dt>
                <dd>
                  <Link to={`/cari/${inv.partyId}`}>{inv.partyCode}</Link> · {inv.partyName} ({inv.partyTaxId})
                </dd>
                <dt>Tip</dt>
                <dd>{INVOICE_TYPES[inv.invoiceType]}</dd>
                <dt>Belge / senaryo</dt>
                <dd>
                  {inv.documentKind
                    ? `${DOCUMENT_KINDS[inv.documentKind]} · ${PROFILES[inv.profile]}`
                    : `Onayda belirlenecek (cari ${inv.partyEInvoiceRegistered ? 'e-Fatura mükellefi' : 'mükellef görünmüyor'})`}
                </dd>
                <dt>Tarih / vade</dt>
                <dd>
                  {formatDate(inv.issueDate)} {inv.issueTime ?? ''} · vade {formatDate(inv.dueDate)}
                </dd>
                {inv.ettn && (
                  <>
                    <dt>ETTN</dt>
                    <dd>
                      <code>{inv.ettn}</code>
                    </dd>
                  </>
                )}
                {inv.originalInvoiceId && (
                  <>
                    <dt>İade edilen</dt>
                    <dd>
                      <Link to={`/faturalar/${inv.originalInvoiceId}`}>{inv.originalInvoiceNo}</Link>
                    </dd>
                  </>
                )}
                <dt>Depo</dt>
                <dd>{inv.warehouseCode ?? '—'}</dd>
                <dt>Not</dt>
                <dd>{inv.notes ?? '—'}</dd>
              </dl>
            </section>
            <section className="card">
              <dl className="dl">
                <dt>Mal/hizmet</dt>
                <dd className="num">{formatMoney(inv.lineExtensionAmount)}</dd>
                <dt>İskonto</dt>
                <dd className="num">{formatMoney(inv.discountTotal)}</dd>
                <dt>KDV matrahı</dt>
                <dd className="num">{formatMoney(inv.taxExclusiveAmount)}</dd>
                <dt>KDV</dt>
                <dd className="num">{formatMoney(inv.vatTotal)}</dd>
                {Number(inv.withholdingTotal) > 0 && (
                  <>
                    <dt>Tevkifat</dt>
                    <dd className="num">−{formatMoney(inv.withholdingTotal)}</dd>
                  </>
                )}
                <dt>
                  <b>Ödenecek</b>
                </dt>
                <dd className="num">
                  <b>
                    {formatAmount(inv.payableAmount, inv.currencyCode)}
                  </b>
                </dd>
                {inv.currencyCode !== 'TRY' && (
                  <>
                    <dt>Kur</dt>
                    <dd className="num">{inv.exchangeRate}</dd>
                  </>
                )}
              </dl>
            </section>
          </div>

          <section className="card">
            <table>
              <thead>
                <tr>
                  <th>#</th>
                  <th>Kalem</th>
                  <th className="num">Miktar</th>
                  <th className="num">Birim fiyat</th>
                  <th className="num">İsk. %</th>
                  <th className="num">Tutar</th>
                  <th className="num">KDV</th>
                </tr>
              </thead>
              <tbody>
                {inv.lines.map((l) => (
                  <tr key={l.id}>
                    <td>{l.lineNo}</td>
                    <td>
                      {l.productCode && <Link to={`/stok/urunler/${l.productId}`}>{l.productCode}</Link>} {l.description}
                      {l.despatchLineId && <span className="badge">İrsaliyeli</span>}
                      {l.withholdingCode && <small className="muted"> · tevkifat {l.withholdingCode} %{Number(l.withholdingRate)}</small>}
                      {l.exemptionCode && <small className="muted"> · istisna {l.exemptionCode}</small>}
                    </td>
                    <td className="num">
                      {formatQty(l.quantity)} {formatUnit(l.unitCode)}
                    </td>
                    <td className="num">{formatMoney(l.unitPrice)}</td>
                    <td className="num">{Number(l.discountRate) ? Number(l.discountRate) : ''}</td>
                    <td className="num">{formatMoney(l.lineAmount)}</td>
                    <td className="num">
                      %{Number(l.vatRate)} · {formatMoney(l.vatAmount)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </section>

          <div className="grid">
            <section className="card">
              <h2>Durum tarihçesi</h2>
              {inv.history.length === 0 && <p className="muted">Henüz yok.</p>}
              <ul className="timeline">
                {inv.history.map((h, i) => (
                  <li key={i}>
                    <b>{INVOICE_STATUSES[h.toStatus]}</b> <small className="muted">{new Date(h.changedAt).toLocaleString('tr-TR')}</small>
                    {h.note && <div className="muted">{readableNote(h.note)}</div>}
                  </li>
                ))}
              </ul>
            </section>
            <section className="card">
              <h2>Entegratör gönderimleri</h2>
              {inv.submissions.length === 0 && <p className="muted">Henüz gönderilmedi.</p>}
              <ul className="timeline">
                {inv.submissions.map((s) => (
                  <li key={s.attemptNo}>
                    <b>Deneme {s.attemptNo}</b> · {SUBMISSION[s.status]}{s.responseMessage && ` · ${s.responseCode ?? ''} ${s.responseMessage}`}
                    <div className="muted">
                      {new Date(s.sentAt).toLocaleString('tr-TR')}
                      {s.checkedAt && ` · son sorgu ${new Date(s.checkedAt).toLocaleString('tr-TR')}`}
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          </div>

          {inv.invoiceNo && <EmailHistory path={`/invoices/${id}/emails`} reloadKey={reload} />}

          {ubl && (
            <section className="card">
              <div className="page-head">
                <h2>UBL-TR XML</h2>
                <button type="button" className="link-button" onClick={() => setUbl(null)}>
                  Kapat
                </button>
              </div>
              <pre className="xml">{ubl}</pre>
            </section>
          )}
        </>
      )}
    </DataState>
  );
}
