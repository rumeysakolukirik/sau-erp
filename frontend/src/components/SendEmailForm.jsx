import { useState } from 'react';
import { fieldErrors } from '../utils/format.js';
import Field from './Field.jsx';

/** Fatura veya ekstreyi PDF ekiyle e-postalama formu. onSend({to, note}) hata fırlatırsa formda gösterilir. */
export default function SendEmailForm({ title, defaultTo, onSend, onClose }) {
  const [form, setForm] = useState({ to: defaultTo ?? '', note: '' });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [sending, setSending] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setSending(true);
    setMessage(null);
    setErrors({});
    try {
      await onSend({ to: form.to.trim(), note: form.note.trim() || null });
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
      setSending(false);
    }
  };

  return (
    <section className="card">
      <h2>{title}</h2>
      {message && <div className="alert" role="alert">{message}</div>}
      <form className="form-grid" onSubmit={submit} noValidate>
        <Field label="Alıcı e-posta adresi" required error={errors.to} wide>
          <input type="email" value={form.to} maxLength={200} autoFocus onChange={(e) => setForm({ ...form, to: e.target.value })} />
        </Field>
        <Field label="Mesajınız (isteğe bağlı)" error={errors.note} wide>
          <textarea rows={3} value={form.note} maxLength={1000} onChange={(e) => setForm({ ...form, note: e.target.value })} />
        </Field>
        <div className="wide actions">
          <button type="submit" className="primary" disabled={sending || !form.to.trim()}>
            {sending ? 'Gönderiliyor…' : 'Gönder'}
          </button>
          <button type="button" onClick={onClose}>Vazgeç</button>
        </div>
      </form>
    </section>
  );
}
