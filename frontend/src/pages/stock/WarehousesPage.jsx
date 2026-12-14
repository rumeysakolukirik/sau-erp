import { useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { fieldErrors } from '../../utils/format.js';

const EMPTY = { id: null, code: '', name: '', address: '' };

export default function WarehousesPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole('DEPO') || hasRole('YONETICI');
  const [reload, setReload] = useState(0);
  const list = useApi(() => api.get('/warehouses'), [reload]);
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  const save = async (e) => {
    e.preventDefault();
    setMessage(null);
    const body = { code: form.code, name: form.name, address: form.address || null };
    try {
      if (form.id) await api.put(`/warehouses/${form.id}`, body);
      else await api.post('/warehouses', body);
      setForm(EMPTY);
      setErrors({});
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  const toggle = async (w) => {
    try {
      await api.post(`/warehouses/${w.id}/${w.active ? 'deactivate' : 'activate'}`);
      setReload((r) => r + 1);
    } catch (err) {
      setMessage(err.message);
    }
  };

  return (
    <>
      <h1>Depolar</h1>
      {canEdit && (
        <section className="card">
          <h2>{form.id ? `Depo düzenle: ${form.code}` : 'Yeni depo'}</h2>
          {message && <div className="alert">{message}</div>}
          <form className="form-grid" onSubmit={save}>
            <Field label="Kod" required error={errors.code}>
              <input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} maxLength={20} />
            </Field>
            <Field label="Ad" required error={errors.name}>
              <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} maxLength={100} />
            </Field>
            <Field label="Adres" error={errors.address} wide>
              <input value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} maxLength={500} />
            </Field>
            <div className="wide actions">
              <button type="submit" className="primary">
                Kaydet
              </button>
              {form.id && (
                <button type="button" onClick={() => setForm(EMPTY)}>
                  Vazgeç
                </button>
              )}
            </div>
          </form>
        </section>
      )}
      <section className="card">
        <DataState {...list}>
          <table>
            <thead>
              <tr>
                <th>Kod</th>
                <th>Ad</th>
                <th>Adres</th>
                <th>Durum</th>
                {canEdit && <th />}
              </tr>
            </thead>
            <tbody>
              {list.data?.map((w) => (
                <tr key={w.id} className={w.active ? '' : 'inactive'}>
                  <td>{w.code}</td>
                  <td>{w.name}</td>
                  <td>{w.address ?? '—'}</td>
                  <td>{w.active ? 'Aktif' : 'Pasif'}</td>
                  {canEdit && (
                    <td className="actions">
                      <button type="button" className="link-button" onClick={() => setForm({ ...w, address: w.address ?? '' })}>
                        Düzenle
                      </button>
                      <button type="button" className="link-button" onClick={() => toggle(w)}>
                        {w.active ? 'Pasife al' : 'Aktifleştir'}
                      </button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </DataState>
      </section>
    </>
  );
}
