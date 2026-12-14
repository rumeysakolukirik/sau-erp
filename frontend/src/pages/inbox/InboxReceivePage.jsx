import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../../api/client.js';

/**
 * Entegratörden e-Fatura alma (sahte entegratör). Gerçek kurulumda entegratör belgeyi kendisi iletir;
 * burada UBL-TR XML dosyası seçilerek ya da yapıştırılarak simüle edilir.
 */
export default function InboxReceivePage() {
  const navigate = useNavigate();
  const [xml, setXml] = useState('');
  const [message, setMessage] = useState(null);

  const readFile = async (e) => {
    const file = e.target.files?.[0];
    if (file) setXml(await file.text());
  };

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    try {
      const doc = await api.post('/inbox/e-invoices', { xml });
      navigate(`/gelen-kutusu/${doc.id}`);
    } catch (err) {
      setMessage([err.message, ...(err.details ?? []).map((d) => d.message)].join(' · '));
    }
  };

  return (
    <form onSubmit={submit}>
      <div className="page-head">
        <h1>e-Fatura al (UBL-TR XML)</h1>
        <div className="actions">
          <Link className="button" to="/gelen-kutusu">
            Vazgeç
          </Link>
          <button type="submit" className="primary" disabled={!xml.trim()}>
            Gelen kutusuna al
          </button>
        </div>
      </div>
      <p className="muted">
        Sahte entegratör: tedarikçinin gönderdiği UBL-TR XML dosyasını seçin veya içeriği yapıştırın. Gönderen VKN ile cari,
        satıcı ürün kodu ile ürün otomatik eşleştirilir; ticari faturada 8 günlük yanıt süresi başlar.
      </p>
      {message && <div className="alert">{message}</div>}
      <section className="card">
        <input type="file" accept=".xml,application/xml,text/xml" onChange={readFile} />
        <textarea className="xml-input" rows={16} value={xml} onChange={(e) => setXml(e.target.value)} placeholder="<Invoice ...>" />
      </section>
    </form>
  );
}
