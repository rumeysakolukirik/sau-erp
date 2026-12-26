import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import { partyLabel, productLabel, searchParties, searchProducts } from '../../api/lookups.js';
import DataState from '../../components/DataState.jsx';
import { LotFields } from '../../components/LotFields.jsx';
import SearchSelect from '../../components/SearchSelect.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import ProcessSteps from '../../components/ProcessSteps.jsx';
import { useApi } from '../../hooks/useApi.js';
import {
  formatAmount,
  formatUnit,
  CHECK_NAMES, formatDate, formatMoney, formatQty, INBOX_SOURCES, INBOX_STATUSES, OBJECTION_METHODS, PROFILES,
} from '../../utils/format.js';
import { approvalSteps } from './approvalSteps.js';
import { daysLeftText, responseState } from './inboxForm.js';
import RejectForm from './RejectForm.jsx';
import { toast } from '../../utils/toast.js';

const ICON = { PASS: '✓', WARN: '!', FAIL: '✗' };

/** Tamamlanınca kısa bildirim çıkan işlemler. Büyük tutarlı fatura kabulden sonra yönetici onayı bekler. */
const DONE = { accept: 'Kararınız kaydedildi', register: 'Fatura kaydedildi, stok ve cari güncellendi' };

export default function InboxDetailPage() {
  const { id } = useParams();
  const { hasRole } = useAuth();
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const [xml, setXml] = useState(null);
  const [rejecting, setRejecting] = useState(false);
  const [register, setRegister] = useState({ warehouseId: '', receiveStock: true, lots: {} });
  const doc = useApi(() => api.get(`/inbox/${id}`), [id, reload]);
  const warehouses = useApi(() => api.get('/warehouses'));
  const clerk = hasRole('MUHASEBE');
  const manager = hasRole('YONETICI');
  const users = useApi(() => (clerk || manager ? api.get('/users') : Promise.resolve([])), [clerk, manager]);
  const d = doc.data;
  const trackedLines = (d?.lines ?? []).filter((l) => l.tracksExpiry);
  const response = d ? responseState(d) : null;
  const steps = d ? approvalSteps(d) : [];
  const open = d && ['NEW', 'IN_REVIEW', 'PENDING_APPROVAL'].includes(d.status);

  const run = async (path, body, confirmText) => {
    if (confirmText && !window.confirm(confirmText)) return;
    setMessage(null);
    try {
      await api.post(`/inbox/${id}/${path}`, body);
      if (DONE[path]) toast(DONE[path]);
      setReload((r) => r + 1);
    } catch (err) {
      setMessage([err.message, ...(err.details ?? []).map((x) => x.message)].join(' · '));
    }
  };

  const reject = async (body) => {
    await api.post(`/inbox/${id}/reject`, body);
    setRejecting(false);
    setReload((r) => r + 1);
  };

  const showXml = async () => {
    try {
      setXml(await api.getText(`/inbox/${id}/xml`));
    } catch (err) {
      setMessage(err.message);
    }
  };

  const canAccept = open && ((d.status !== 'PENDING_APPROVAL' && (clerk || manager)) || (d.status === 'PENDING_APPROVAL' && manager));

  return (
    <DataState {...doc}>
      {d && (
        <>
          <div className="page-head">
            <h1>
              {d.invoiceNo} <span className={`badge ib-${d.status.toLowerCase()}`}>{INBOX_STATUSES[d.status]}</span>
            </h1>
            <div className="actions">
              <Link className="button" to="/gelen-kutusu">
                ‹ Liste
              </Link>
              {d.hasXml && (
                <button type="button" onClick={showXml}>
                  XML
                </button>
              )}
              {d.attachmentId && (
                <button type="button" onClick={() => api.openBlob(`/attachments/${d.attachmentId}`).catch((e) => setMessage(e.message))}>
                  Dosya: {d.attachmentName}
                </button>
              )}
              {open && (clerk || manager) && (
                <button type="button" onClick={() => run('recheck')}>
                  Kontrolleri yenile
                </button>
              )}
              {canAccept && (
                <button type="button" className="primary" onClick={() => run('accept', undefined,
                  d.approvalRequired && !manager
                    ? `Tutar onay limitini (${formatMoney(d.approvalLimit)} TL) aşıyor; belge yönetici onayına gönderilecek. Devam edilsin mi?`
                    : d.profile === 'TICARIFATURA' ? 'Faturaya KABUL yanıtı gönderilecek. Devam edilsin mi?' : null)}>
                  {d.status === 'PENDING_APPROVAL' ? 'Yönetici olarak onayla' : 'Kabul et'}
                </button>
              )}
              {open && (d.status !== 'PENDING_APPROVAL' ? clerk || manager : manager) && (
                <button type="button" onClick={() => setRejecting(true)}>
                  Reddet
                </button>
              )}
            </div>
          </div>
          {message && <div className="alert">{message}</div>}
          {rejecting && open && <RejectForm document={d} onReject={reject} onClose={() => setRejecting(false)} />}
          {d.status === 'PENDING_APPROVAL' && (
            <div className="info waiting">
              Onay limiti ({formatMoney(d.approvalLimit)} TL) aşıldığı için yönetici onayı bekleniyor
              {d.approvalRequestedAt && ` · ${new Date(d.approvalRequestedAt).toLocaleString('tr-TR')}`}.
            </div>
          )}

          {response?.detail && (
            <div className={d.response.status === 'FAILED' ? 'alert' : 'info waiting'}>
              {response.detail}{' '}
              {d.response.status === 'FAILED' && (clerk || manager) && (
                <button type="button" onClick={() => run('resend-response')}>
                  Yanıtı yeniden gönder
                </button>
              )}
            </div>
          )}

          <ProcessSteps title="Onay adımları" steps={steps} />

          <div className="grid">
            <section className="card">
              <h2>Belge</h2>
              <dl className="dl">
                <dt>Kaynak</dt>
                <dd>
                  {INBOX_SOURCES[d.source]} {d.profile && `· ${PROFILES[d.profile]}`}
                </dd>
                <dt>Gönderen</dt>
                <dd>
                  {d.senderTitle ?? '—'} <small className="muted">{d.senderTaxId}</small>
                </dd>
                <dt>Tarih / vade</dt>
                <dd>
                  {formatDate(d.issueDate)} · {formatDate(d.dueDate)}
                </dd>
                {d.ettn && (
                  <>
                    <dt>ETTN</dt>
                    <dd>
                      <code>{d.ettn}</code>
                    </dd>
                  </>
                )}
                {d.responseDeadline && (
                  <>
                    <dt>Yanıt süresi</dt>
                    <dd className={d.daysLeft <= 2 ? 'debt' : ''}>
                      {formatDate(d.responseDeadline)}
                      {daysLeftText(d.daysLeft)}
                    </dd>
                  </>
                )}
                {response && (
                  <>
                    <dt>{response.label}</dt>
                    <dd>
                      <span className={`badge ${response.tone}`}>{response.text}</span>
                      {response.sentAt && ` ${new Date(response.sentAt).toLocaleString('tr-TR')}`}
                    </dd>
                  </>
                )}
                <dt>Tutar</dt>
                <dd>
                  Matrah {formatMoney(d.taxExclusiveAmount)} · KDV {formatMoney(d.vatTotal)} ·{' '}
                  <b>
                    {formatAmount(d.payableAmount, d.currencyCode)}
                  </b>
                </dd>
                {d.rejectReason && (
                  <>
                    <dt>Ret gerekçesi</dt>
                    <dd>{d.rejectReason}</dd>
                  </>
                )}
                {d.objectionMethod && (
                  <>
                    <dt>İtiraz</dt>
                    <dd>{OBJECTION_METHODS[d.objectionMethod]} · {d.objectionReference} · {formatDate(d.objectionDate)}</dd>
                  </>
                )}
                {d.decidedAt && (
                  <>
                    <dt>Karar</dt>
                    <dd>
                      {new Date(d.decidedAt).toLocaleString('tr-TR')} · {d.decidedByName ?? 'Sistem (süre doldu)'}
                    </dd>
                  </>
                )}
                {d.purchaseInvoiceId && (
                  <>
                    <dt>Alış faturası</dt>
                    <dd>{d.purchaseInvoiceNo}</dd>
                  </>
                )}
              </dl>
            </section>
            <section className="card">
              <h2>Kontroller</h2>
              <ul className="checks">
                {d.checks.map((c) => (
                  <li key={c.code} className={`check-${c.result.toLowerCase()}`}>
                    <span className="check-icon">{ICON[c.result]}</span>
                    <div>
                      <b>{CHECK_NAMES[c.code]}</b>
                      <div className="muted">{c.message}</div>
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          </div>

          <div className="grid">
            <section className="card">
              <h2>Tedarikçi</h2>
              {d.partyId ? (
                <p>
                  <Link to={`/cari/${d.partyId}`}>{d.partyCode}</Link> · {d.partyName}
                </p>
              ) : (
                <p className="debt">Gönderen bir cari kartla eşleşmedi.</p>
              )}
              {open && clerk && (
                <>
                  <SearchSelect value={null} onChange={(p) => p && run('match-party', { id: p.id })}
                    search={(q, signal) => searchParties(q || d.senderTaxId, 'SUPPLIER', signal)} label={partyLabel}
                    placeholder="Tedarikçi ara ve eşleştir…" />
                  {!d.partyId && (
                    <Link className="button" to={`/cari/yeni?role=SUPPLIER&taxId=${d.senderTaxId}&title=${encodeURIComponent(d.senderTitle ?? '')}`}>
                      Tedarikçi kartı oluştur
                    </Link>
                  )}
                </>
              )}
            </section>
            <section className="card">
              <h2>Sorumlu</h2>
              {open && (clerk || manager) ? (
                <select value={d.assignedTo ?? ''} onChange={(e) => e.target.value && run('assign', { id: Number(e.target.value) })}>
                  <option value="">Atanmadı</option>
                  {users.data?.map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.fullName}
                    </option>
                  ))}
                </select>
              ) : (
                <p>{d.assignedToName ?? '—'}</p>
              )}
            </section>
          </div>

          <section className="card">
            <h2>Kalemler</h2>
            <table>
              <thead>
                <tr>
                  <th>#</th>
                  <th>Açıklama</th>
                  <th className="num">Miktar</th>
                  <th className="num">Birim fiyat</th>
                  <th className="num">Tutar</th>
                  <th className="num">KDV</th>
                  <th>Ürün eşleşmesi</th>
                </tr>
              </thead>
              <tbody>
                {d.lines.map((l) => (
                  <tr key={l.id}>
                    <td>{l.lineNo}</td>
                    <td>
                      {l.description} {l.sellerItemCode && <small className="muted">({l.sellerItemCode})</small>}
                    </td>
                    <td className="num">
                      {formatQty(l.quantity)} {formatUnit(l.unitCode)}
                    </td>
                    <td className="num">{formatMoney(l.unitPrice)}</td>
                    <td className="num">{formatMoney(l.lineAmount)}</td>
                    <td className="num">
                      %{Number(l.vatRate)} · {formatMoney(l.vatAmount)}
                    </td>
                    <td style={{ minWidth: 260 }}>
                      {l.matchedProductId ? (
                        <Link to={`/stok/urunler/${l.matchedProductId}`}>{l.matchedProductCode}</Link>
                      ) : (
                        <span className="muted">Eşleşmedi</span>
                      )}
                      {open && clerk && (
                        <SearchSelect value={null} onChange={(p) => p && run(`lines/${l.id}/match-product`, { id: p.id })}
                          search={(q, signal) => searchProducts(q, {}, signal)} label={productLabel} placeholder="Ürün ara…" />
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </section>

          {d.status === 'ACCEPTED' && clerk && (
            <section className="card">
              <h2>Alış faturasına aktar</h2>
              <div className="filters">
                <label className="check">
                  <input type="checkbox" checked={register.receiveStock}
                    onChange={(e) => setRegister({ ...register, receiveStock: e.target.checked })} />
                  Stok girişi yap (mal irsaliyeyle girdiyse işareti kaldırın)
                </label>
                {register.receiveStock && (
                  <select value={register.warehouseId} onChange={(e) => setRegister({ ...register, warehouseId: e.target.value })}>
                    <option value="">Depo seçin</option>
                    {warehouses.data?.filter((w) => w.active).map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.code} · {w.name}
                      </option>
                    ))}
                  </select>
                )}
                <button type="button" className="primary" onClick={() => run('register', {
                  warehouseId: register.receiveStock && register.warehouseId ? Number(register.warehouseId) : null,
                  receiveStock: register.receiveStock,
                  lots: register.receiveStock ? trackedLines.map((l) => ({
                    lineId: l.id, lotNo: register.lots[l.id]?.lotNo ?? null, expiryDate: register.lots[l.id]?.expiryDate || null,
                  })) : [],
                }, 'Alış faturası oluşturulacak; cari alacak ve stok hareketleri yazılacak. Devam edilsin mi?')}>
                  Kayda al
                </button>
              </div>
              {register.receiveStock && trackedLines.map((l) => (
                <div key={l.id} className="form-grid sub">
                  <div><b>{l.description}</b><br /><small className="muted">{formatQty(l.quantity)} · partiyle izleniyor</small></div>
                  <LotFields value={register.lots[l.id] ?? {}}
                    onChange={(patch) => setRegister({ ...register, lots: { ...register.lots, [l.id]: { ...register.lots[l.id], ...patch } } })} />
                </div>
              ))}
            </section>
          )}

          {xml && (
            <section className="card">
              <div className="page-head">
                <h2>UBL-TR XML</h2>
                <button type="button" className="link-button" onClick={() => setXml(null)}>
                  Kapat
                </button>
              </div>
              <pre className="xml">{xml}</pre>
            </section>
          )}
        </>
      )}
    </DataState>
  );
}
