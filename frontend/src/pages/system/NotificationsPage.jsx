import { useEffect, useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { fieldErrors } from '../../utils/format.js';

/** Kullanıcının kendi bildirim adresi ve abonelikleri (EPS-03). */
export default function NotificationsPage() {
  const { hasRole } = useAuth();
  const settings = useApi(() => api.get('/me/notifications'));
  const [form, setForm] = useState(null);
  const [effective, setEffective] = useState(null);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);   // {ok, text}

  const load = (s) => {
    setForm({ email: s.email ?? '', approvals: s.approvals, dailySummary: s.dailySummary });
    setEffective(s.effectiveEmail ?? null);
  };
  useEffect(() => {
    if (settings.data) load(settings.data);
  }, [settings.data]);

  const act = async (fn) => {
    setMessage(null);
    setErrors({});
    try {
      setMessage(await fn());
    } catch (err) {
      setMessage({ ok: false, text: err.message });
      setErrors(fieldErrors(err));
    }
  };
  const save = (e) => {
    e.preventDefault();
    act(async () => {
      load(await api.put('/me/notifications', { ...form, email: form.email.trim() || null }));
      return { ok: true, text: 'Ayarlarınız kaydedildi' };
    });
  };
  const send = (path) => act(async () => {
    const r = await api.post(`/me/notifications/${path}`);
    return { ok: r.queued, text: r.message };
  });

  return (
    <>
      <h1>Bildirim ayarlarım</h1>
      {message && <div className={message.ok ? 'info' : 'alert'} role="status">{message.text}</div>}
      <DataState {...settings}>
        {form && (
          <section className="card narrow">
            <form className="stack" onSubmit={save} noValidate>
              <Field label="Bildirimlerin geleceği e-posta adresi" error={errors.email}>
                <input type="email" value={form.email} maxLength={200} placeholder="ad.soyad@ornek.com"
                  onChange={(e) => setForm({ ...form, email: e.target.value })} />
              </Field>
              {!effective && <p className="warn-text">Kayıtlı gerçek bir adresiniz yok; size e-posta gönderilemiyor.</p>}
              <label className="check">
                <input type="checkbox" checked={form.dailySummary} onChange={(e) => setForm({ ...form, dailySummary: e.target.checked })} />
                Her sabah 08:30’da bugünkü işlerimin özetini gönder
              </label>
              {(hasRole('YONETICI') || hasRole('MUHASEBE')) && (
                <label className="check">
                  <input type="checkbox" checked={form.approvals} onChange={(e) => setForm({ ...form, approvals: e.target.checked })} />
                  {hasRole('YONETICI') ? 'Onayımı bekleyen fatura olduğunda haber ver' : 'Onaya gönderdiğim fatura karara bağlanınca haber ver'}
                </label>
              )}
              <div className="actions">
                <button type="submit" className="primary">Kaydet</button>
                <button type="button" disabled={!effective} onClick={() => send('test')}>Deneme e-postası gönder</button>
                <button type="button" disabled={!effective} onClick={() => send('summary')}>Bugünün özetini şimdi gönder</button>
              </div>
            </form>
          </section>
        )}
      </DataState>
    </>
  );
}
