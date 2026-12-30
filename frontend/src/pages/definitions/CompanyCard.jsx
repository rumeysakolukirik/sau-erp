import { useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useApi } from '../../hooks/useApi.js';
import { COMPANY_FIELDS, companyBody, companyErrors, companyForm } from '../../utils/definitions.js';
import { fieldErrors } from '../../utils/format.js';
import { toast } from '../../utils/toast.js';

function CompanyForm({ company, onSaved, onClose }) {
  const [form, setForm] = useState(() => companyForm(company));
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);

  const save = async (e) => {
    e.preventDefault();
    setMessage(null);
    const found = companyErrors(form);
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setBusy(true);
    try {
      await api.put('/definitions/company', companyBody(form, company.id));
      toast('Şirket bilgisi kaydedildi');
      onSaved();
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
      setBusy(false);
    }
  };

  return (
    <form className="form-grid" onSubmit={save} noValidate>
      <div className="info wide">Yeni bilgi, bundan sonra onaylanan faturalarda ve sevk edilen transferlerde görünür. Kesilmiş faturalar eski bilgiyle kalır.</div>
      {message && <div className="alert wide" role="alert">{message}</div>}
      {COMPANY_FIELDS.map((f) => (
        <Field key={f.key} label={f.label} required={f.required} wide={f.wide} error={errors[f.key]}>
          <input value={form[f.key]} maxLength={f.max} onChange={(e) => setForm({ ...form, [f.key]: e.target.value })} />
        </Field>
      ))}
      <div className="wide actions">
        <button type="submit" className="primary" disabled={busy}>Kaydet</button>
        <button type="button" onClick={onClose}>Vazgeç</button>
      </div>
    </form>
  );
}

/** Belgelerde görünen şirket bilgisi (TAN-01). */
export default function CompanyCard({ canEdit }) {
  const [reload, setReload] = useState(0);
  const [editing, setEditing] = useState(false);
  const company = useApi(() => api.get('/definitions/company'), [reload]);

  return (
    <section className="card">
      <div className="page-head">
        <h2>Şirket Bilgisi</h2>
        {canEdit && !editing && company.data && <button type="button" onClick={() => setEditing(true)}>Değiştir</button>}
      </div>
      <DataState {...company}>
        {editing ? (
          <CompanyForm company={company.data} onClose={() => setEditing(false)}
            onSaved={() => { setEditing(false); setReload((r) => r + 1); }} />
        ) : (
          <table>
            <tbody>
              {COMPANY_FIELDS.filter((f) => f.required || company.data?.[f.key]).map((f) => (
                <tr key={f.key}><th scope="row">{f.label}</th><td>{company.data?.[f.key]}</td></tr>
              ))}
            </tbody>
          </table>
        )}
      </DataState>
    </section>
  );
}
