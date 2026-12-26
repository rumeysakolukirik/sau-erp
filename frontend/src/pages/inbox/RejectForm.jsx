import { useState } from 'react';
import Field from '../../components/Field.jsx';
import { fieldErrors, OBJECTION_METHODS } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';

/** Ret formu. Temel e-Fatura sistemden reddedilemez; dışarıda yapılan itirazın bilgisi istenir (BR-25). */
export default function RejectForm({ document: d, onReject, onClose }) {
  const basic = d.source === 'E_INVOICE' && d.profile === 'TEMELFATURA';
  const today = localIsoDate();
  const [form, setForm] = useState({ reason: '', objectionMethod: '', objectionReference: '', objectionDate: today });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    setErrors({});
    try {
      await onReject(basic ? { ...form, objectionMethod: form.objectionMethod || null } : { reason: form.reason });
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  return (
    <section className="card">
      <h2>Faturayı reddet</h2>
      {basic && (
        <p className="warn-text">
          Temel e-Fatura sistem üzerinden reddedilemez. Önce KEP, noter veya taahhütlü mektupla itiraz edin, sonra bilgisini buraya yazın.
        </p>
      )}
      {message && <div className="alert" role="alert">{message}</div>}
      <form className="form-grid" onSubmit={submit} noValidate>
        <Field label="Ret gerekçesi" required error={errors.reason} wide>
          <input value={form.reason} maxLength={500} autoFocus onChange={set('reason')} />
        </Field>
        {basic && (
          <>
            <Field label="İtiraz yolu" required error={errors.objectionMethod}>
              <select value={form.objectionMethod} onChange={set('objectionMethod')}>
                <option value="">Seçin</option>
                {Object.entries(OBJECTION_METHODS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </Field>
            <Field label="Belge / gönderi no" required error={errors.objectionReference}>
              <input value={form.objectionReference} maxLength={100} onChange={set('objectionReference')} />
            </Field>
            <Field label="İtiraz tarihi" required error={errors.objectionDate}>
              <input type="date" max={today} value={form.objectionDate} onChange={set('objectionDate')} />
            </Field>
          </>
        )}
        <div className="wide actions">
          <button type="submit" className="primary" disabled={!form.reason.trim()}>
            {d.profile === 'TICARIFATURA' ? 'Ret yanıtını gönder' : 'Reddi kaydet'}
          </button>
          <button type="button" onClick={onClose}>Vazgeç</button>
        </div>
      </form>
    </section>
  );
}
