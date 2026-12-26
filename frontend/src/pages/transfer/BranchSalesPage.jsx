import { useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatDate, formatDateTime, formatMoney, formatQty } from '../../utils/format.js';

const days = (f) => (f.firstDay === f.lastDay ? formatDate(f.firstDay) : `${formatDate(f.firstDay)} - ${formatDate(f.lastDay)}`);

/** Şubelerin gün sonu satışı (SUB-02). Satış stoktan düşer, satış hızı transfer önerisinde kullanılır. */
export default function BranchSalesPage() {
  const { hasRole } = useAuth();
  const [file, setFile] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [done, setDone] = useState(null);
  const [reload, setReload] = useState(0);
  const files = useApi(() => api.get('/branch-sales'), [reload]);

  const submit = async (e) => {
    e.preventDefault();
    const form = e.target;
    setBusy(true);
    setError(null);
    setDone(null);
    try {
      const f = await api.upload('/branch-sales', file);
      setDone(`${f.rowCount} satır işlendi, ${formatQty(f.quantity)} birim stoktan düştü. Transfer önerileri de yenilendi.`);
      setReload((r) => r + 1);
    } catch (err) {
      setError(err);
    } finally {
      // Hatada da boşaltılır: tarayıcı düzeltilip kaydedilen dosyayı eski seçimle yükleyemez, yeniden seçilmelidir
      setFile(null);
      form.reset();
      setBusy(false);
    }
  };

  return (
    <>
      <h1>Gün Sonu Satışı</h1>
      {(hasRole('DEPO') || hasRole('MUHASEBE')) && (
        <section className="card">
          <h2>Dosya yükle</h2>
          <p className="muted">
            CSV başlıkları: <code>sube_kodu;tarih;urun_kodu;miktar;tutar</code>. Bir satır hatalıysa dosyanın hiçbir satırı işlenmez.
          </p>
          {done && <div className="info">{done}</div>}
          {error && (
            <div className="alert">
              {error.message}
              {error.details?.length > 0 && <ul>{error.details.map((d, i) => <li key={i}>{d.field.startsWith('satir') ? `${d.field.replace('satir', 'Satır')}: ` : ''}{d.message}</li>)}</ul>}
            </div>
          )}
          <form className="form-grid" onSubmit={submit}>
            <Field label="Kasa programının verdiği dosya" required wide>
              <input type="file" accept=".csv,text/csv" onChange={(e) => setFile(e.target.files[0] ?? null)} />
            </Field>
            <div className="wide actions"><button type="submit" className="primary" disabled={!file || busy}>{busy ? 'İşleniyor' : 'Satışları işle'}</button></div>
          </form>
        </section>
      )}
      <section className="card">
        <h2>İşlenen dosyalar</h2>
        <DataState {...files}>
          {files.data?.length === 0 ? <p className="empty">Henüz dosya yok. İlk dosya işlenince şubelerin satış hızı hesaplanmaya başlar.</p> : (
            <table>
              <thead>
                <tr><th>Satış günü</th><th>Şube</th><th>Dosya</th><th className="num">Satır</th><th className="num">Miktar</th><th className="num">Tutar</th><th>Yükleyen</th></tr>
              </thead>
              <tbody>
                {files.data?.map((f) => (
                  <tr key={f.id}>
                    <td>{days(f)}</td>
                    <td>{f.branches}</td>
                    <td>{f.fileName}</td>
                    <td className="num">{f.rowCount}</td>
                    <td className="num">{formatQty(f.quantity)}</td>
                    <td className="num">{formatMoney(f.amountTry)} ₺</td>
                    <td>{f.uploadedByName} <small className="muted">{formatDateTime(f.uploadedAt)}</small></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </DataState>
      </section>
    </>
  );
}
