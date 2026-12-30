import { useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useApi } from '../../hooks/useApi.js';
import { deactivateWarning } from '../../utils/definitions.js';
import { fieldErrors } from '../../utils/format.js';
import { toast } from '../../utils/toast.js';

/**
 * Birim ve KDV oranı kartı (TAN-02, TAN-03): ikisinin kuralı aynıdır. Kullanılmış tanımın `lockable` alanları kilitlenir,
 * tanım silinmez, pasife alınır.
 *
 * fields: [{key, label, max, type, lockable, render}], kind: 'unit' | 'vat'
 */
export default function DefinitionCard({ title, path, kind, fields, canEdit }) {
  const [reload, setReload] = useState(0);
  const [form, setForm] = useState(null);         // {id, version, used, ...alanlar}; id yoksa yeni kayıt
  const [confirm, setConfirm] = useState(null);   // {item, usage, action: 'deactivate' | 'delete'}
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);
  const list = useApi(() => api.get(path), [reload]);

  const run = async (work, done) => {
    setMessage(null);
    setErrors({});
    setBusy(true);
    try {
      await work();
      if (done) {
        toast(done);
        setForm(null);
        setConfirm(null);
        setReload((r) => r + 1);
      }
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
    setBusy(false);
  };

  const usageOf = (item) => api.get(`${path}/${item.id}/usage`);
  const startNew = () => {
    setMessage(null);
    setErrors({});
    setConfirm(null);
    setForm(Object.fromEntries(fields.map((f) => [f.key, ''])));
  };
  const startEdit = (item) => run(async () => {
    const usage = await usageOf(item);
    setConfirm(null);
    setForm({ ...item, used: usage.used });
  });
  const ask = (item, action) => run(async () => {
    const usage = await usageOf(item);
    setForm(null);
    setConfirm({ item, usage, action });
  });

  const save = (e) => {
    e.preventDefault();
    const body = Object.fromEntries(fields.map((f) => [f.key, form[f.key]]));
    run(() => (form.id
      ? api.put(`${path}/${form.id}`, { ...body, version: form.version })
      : api.post(path, body)), 'Tanım kaydedildi');
  };

  return (
    <section className="card">
      <div className="page-head">
        <h2>{title}</h2>
        {canEdit && !form && <button type="button" onClick={startNew}>Ekle</button>}
      </div>
      {message && <div className="alert" role="alert">{message}</div>}
      {form && (
        <form className="form-grid" onSubmit={save} noValidate>
          {form.used && <div className="info wide">Bu tanım kullanılmış. Eski faturalar değişmesin diye yalnızca adı düzenlenebilir.</div>}
          {fields.map((f) => (
            <Field key={f.key} label={f.label} required error={errors[f.key]}>
              <input type={f.type ?? 'text'} step={f.type === 'number' ? '0.01' : undefined} maxLength={f.max}
                disabled={Boolean(form.used && f.lockable)} value={form[f.key]}
                onChange={(e) => setForm({ ...form, [f.key]: e.target.value })} />
            </Field>
          ))}
          <div className="wide actions">
            <button type="submit" className="primary" disabled={busy}>Kaydet</button>
            <button type="button" onClick={() => setForm(null)}>Vazgeç</button>
          </div>
        </form>
      )}
      {confirm && (
        <div className="info waiting" role="alertdialog" aria-label={`${confirm.item.name} için onay`}>
          <p>
            <b>{confirm.item.name}: </b>
            {confirm.action === 'deactivate' && deactivateWarning(kind, confirm.usage)}
            {confirm.action === 'delete' && (confirm.usage.used
              ? 'Kullanılmış tanım silinemez. İsterseniz pasife alın; kesilmiş faturalar etkilenmez.'
              : 'Hiç kullanılmamış. Silinirse geri alınamaz.')}
          </p>
          <div className="actions">
            {confirm.action === 'delete' && !confirm.usage.used && (
              <button type="button" className="danger" disabled={busy}
                onClick={() => run(() => api.delete(`${path}/${confirm.item.id}`), 'Tanım silindi')}>Sil</button>
            )}
            {(confirm.action === 'deactivate' || (confirm.usage.used && confirm.item.active)) && (
              <button type="button" className="primary" disabled={busy}
                onClick={() => run(() => api.post(`${path}/${confirm.item.id}/deactivate`), 'Tanım pasife alındı')}>Pasife al</button>
            )}
            <button type="button" onClick={() => setConfirm(null)}>Vazgeç</button>
          </div>
        </div>
      )}
      <DataState loading={list.loading && !list.data} error={list.error}>
        <table>
          <thead>
            <tr>
              {fields.map((f) => <th key={f.key}>{f.label}</th>)}
              <th>Durum</th>
              {canEdit && <th />}
            </tr>
          </thead>
          <tbody>
            {list.data?.map((item) => (
              <tr key={item.id} className={item.active ? '' : 'inactive'}>
                {fields.map((f) => <td key={f.key}>{f.render ? f.render(item) : item[f.key]}</td>)}
                <td>{item.active ? 'Aktif' : 'Pasif'}</td>
                {canEdit && (
                  <td>
                    <div className="actions end">
                      <button type="button" className="link-button" disabled={busy} onClick={() => startEdit(item)}>Düzenle</button>
                      {item.active
                        ? <button type="button" className="link-button" disabled={busy} onClick={() => ask(item, 'deactivate')}>Pasife al</button>
                        : <button type="button" className="link-button" disabled={busy}
                          onClick={() => run(() => api.post(`${path}/${item.id}/activate`), 'Tanım aktifleştirildi')}>Aktifleştir</button>}
                      <button type="button" className="link-button danger" disabled={busy} onClick={() => ask(item, 'delete')}>Sil</button>
                    </div>
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </DataState>
    </section>
  );
}
