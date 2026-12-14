import { useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatMoney } from '../../utils/format.js';

const STATUS = {
  VALIDATED: ['Doğrulandı (deneme)', 'status-approved'],
  IMPORTED: ['Aktarıldı', 'status-invoiced'],
  FAILED: ['Hatalı', 'status-draft'],
  ROLLED_BACK: ['Geri alındı', 'status-cancelled'],
};
const ORDER = 'Önerilen sıra: cari kartlar → ürün kartları → cari / stok / kasa-banka açılışları.';

function BatchResult({ b }) {
  const [label, cls] = STATUS[b.status] ?? [b.status, ''];
  const matched = b.targetControlTotal !== null && Number(b.targetControlTotal) === Number(b.sourceControlTotal);
  return (
    <section className="card">
      <h2>
        Paket #{b.id} · {b.entityLabel} <span className={`badge ${cls}`}>{label}</span>
      </h2>
      <p>
        <b>{b.fileName}</b> — {b.rowCount} satır, {b.successCount} geçerli, {b.errorCount} hata.
        {b.failureMessage && <span className="debt"> {b.failureMessage}</span>}
      </p>
      <p className="muted">
        Kontrol toplamı ({b.controlTotalName}): dosya <b>{formatMoney(b.sourceControlTotal)}</b>
        {b.targetControlTotal !== null && (
          <> · veritabanı <b>{formatMoney(b.targetControlTotal)}</b> {matched && <span className="ok-text">✓ mutabık</span>}</>
        )}
      </p>
      {b.errors.length > 0 && (
        <table>
          <thead><tr><th className="num">Satır</th><th>Alan</th><th>Hata</th></tr></thead>
          <tbody>
            {b.errors.map((e, i) => (
              <tr key={i}><td className="num">{e.rowNo}</td><td>{e.field}</td><td>{e.message}</td></tr>
            ))}
          </tbody>
        </table>
      )}
      {b.errorCount > b.errors.length && <p className="muted">İlk {b.errors.length} hata gösteriliyor.</p>}
    </section>
  );
}

/**
 * Veri geçişi (GEC-01..06): şablon indir → dosyayı doğrula (deneme) → hatasızsa aktar → mutabakatı gör →
 * gerekirse paketi geri al. Aktarım ve geri alma yalnızca yöneticiye açıktır.
 */
export default function MigrationPage() {
  const { hasRole } = useAuth();
  const admin = hasRole('YONETICI');
  const entities = useApi(() => api.get('/migration/entities'), []);
  const [reload, setReload] = useState(0);
  const batches = useApi(() => api.get('/migration/batches'), [reload]);
  const [entity, setEntity] = useState('PARTY');
  const [file, setFile] = useState(null);
  const [result, setResult] = useState(null);
  const [validatedFor, setValidatedFor] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const info = entities.data?.find((e) => e.entity === entity);
  const fileKey = file ? `${entity}:${file.name}:${file.size}:${file.lastModified}` : null;

  const run = async (dryRun) => {
    if (!file) return;
    if (!dryRun && !window.confirm(`${info?.label}: ${file.name} aktarılacak. Devam edilsin mi?`)) return;
    setBusy(true);
    setError(null);
    try {
      const r = await api.upload(`/migration/${entity}`, file, { dryRun });
      setResult(r);
      setValidatedFor(dryRun && r.status === 'VALIDATED' ? fileKey : null);
      setReload((n) => n + 1);
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  const rollback = async (b) => {
    if (!window.confirm(`Paket #${b.id} (${b.entityLabel}) geri alınacak; aktarılan kayıtlar silinecek. Emin misiniz?`)) return;
    setError(null);
    try {
      setResult(await api.post(`/migration/batches/${b.id}/rollback`));
      setReload((n) => n + 1);
    } catch (e) {
      setError(e);
    }
  };

  const show = async (id) => {
    try {
      setResult(await api.get(`/migration/batches/${id}`));
    } catch (e) {
      setError(e);
    }
  };

  return (
    <>
      <h1>Veri Geçişi</h1>
      <p className="muted">
        Eski sistemden CSV ile aktarım. Dosya önce <b>doğrulanır</b> (veritabanına yazılmaz); hatasızsa tek seferde
        aktarılır, toplamlar karşılaştırılır (mutabakat) ve gerekirse paket geri alınabilir. {ORDER}
      </p>
      {error && (
        <div className="alert">
          {error.message}
          {error.details?.map((d) => <div key={d.field + d.message}>{d.message}</div>)}
        </div>
      )}
      <section className="card">
        <DataState {...entities}>
          <div className="filters">
            <select value={entity} onChange={(e) => { setEntity(e.target.value); setValidatedFor(null); }}>
              {entities.data?.map((e) => <option key={e.entity} value={e.entity}>{e.label}</option>)}
            </select>
            <button type="button" onClick={() => api.download(`/migration/templates/${entity}`).catch(setError)}>
              Şablonu indir
            </button>
            <input type="file" accept=".csv,text/csv" onChange={(e) => { setFile(e.target.files?.[0] ?? null); setValidatedFor(null); }} />
            <button type="button" disabled={!file || busy} onClick={() => run(true)}>Doğrula (deneme)</button>
            {admin && (
              <button type="button" className="primary" disabled={!file || busy || validatedFor !== fileKey}
                title={validatedFor !== fileKey ? 'Önce dosyayı hatasız doğrulayın' : ''} onClick={() => run(false)}>
                Aktar
              </button>
            )}
          </div>
          {info && (
            <p className="muted">
              Sütunlar: {info.columns.map((c) => (info.required.includes(c) ? `${c}*` : c)).join(', ')} — * zorunlu.
              Ayraç ";" veya ","; ondalık "1.234,56" ya da "1234.56"; tarih "31.12.2026".
              {!admin && ' Aktarımı yalnızca yönetici yapabilir.'}
            </p>
          )}
        </DataState>
      </section>

      {result && <BatchResult b={result} />}

      <section className="card">
        <h2>Aktarım geçmişi</h2>
        <DataState {...batches}>
          <table>
            <thead>
              <tr>
                <th>#</th><th>Tür</th><th>Dosya</th><th>Durum</th><th className="num">Satır</th>
                <th className="num">Kontrol toplamı</th><th>Tarih</th><th />
              </tr>
            </thead>
            <tbody>
              {batches.data?.length === 0 && <tr><td colSpan={8} className="muted">Henüz aktarım yok</td></tr>}
              {batches.data?.map((b) => {
                const [label, cls] = STATUS[b.status] ?? [b.status, ''];
                return (
                  <tr key={b.id}>
                    <td><button type="button" className="link-button" onClick={() => show(b.id)}>#{b.id}</button></td>
                    <td>{b.entityLabel}</td>
                    <td>{b.fileName}</td>
                    <td><span className={`badge ${cls}`}>{label}</span></td>
                    <td className="num">{b.rowCount}{b.errorCount ? ` (${b.errorCount} hata)` : ''}</td>
                    <td className="num">{formatMoney(b.targetControlTotal ?? b.sourceControlTotal)}</td>
                    <td>{new Date(b.startedAt).toLocaleString('tr-TR')}</td>
                    <td>
                      {admin && b.status === 'IMPORTED' && (
                        <button type="button" className="link-button danger" onClick={() => rollback(b)}>Geri al</button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </DataState>
      </section>
    </>
  );
}
