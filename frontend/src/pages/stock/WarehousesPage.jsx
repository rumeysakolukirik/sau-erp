import { useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { fieldErrors, ROLE_LABELS, WAREHOUSE_KINDS } from '../../utils/format.js';

const EMPTY = { id: null, code: '', name: '', address: '', kind: 'CENTRAL', regionId: '' };

/** Bölge ekleme (yalnızca yönetici). */
function Regions({ regions, onChange }) {
  const [form, setForm] = useState({ code: '', name: '' });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  const save = async (e) => {
    e.preventDefault();
    setMessage(null);
    try {
      await api.post('/regions', form);
      setForm({ code: '', name: '' });
      setErrors({});
      onChange();
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  return (
    <section className="card">
      <h2>Bölgeler</h2>
      <p className="muted">{regions.length === 0 ? 'Şube açmadan önce en az bir bölge ekleyin.' : regions.map((r) => r.name).join(', ')}</p>
      {message && <div className="alert">{message}</div>}
      <form className="form-grid" onSubmit={save}>
        <Field label="Kod" required error={errors.code}>
          <input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} maxLength={20} />
        </Field>
        <Field label="Ad" required error={errors.name}>
          <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} maxLength={100} />
        </Field>
        <button type="submit">Bölge ekle</button>
      </form>
    </section>
  );
}

/** Kim hangi bölgeyi veya şubeyi görür (SUB-01). */
function UserScopes({ regions, branches }) {
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState(null);
  const users = useApi(() => api.get('/regions/users'), [reload]);

  const assign = async (u, patch) => {
    setMessage(null);
    try {
      await api.put(`/regions/users/${u.userId}`, { regionId: u.regionId ?? null, warehouseId: u.warehouseId ?? null, ...patch });
    } catch (err) {
      setMessage(err.message);
    }
    setReload((r) => r + 1);
  };

  return (
    <section className="card">
      <h2>Kim nereyi görür?</h2>
      <p className="muted">Bölge müdürü yalnızca kendi bölgesini, şubeye atanan depo çalışanı yalnızca kendi şubesini görür. Listede uygulamaya en az bir kez girmiş kişiler vardır.</p>
      {message && <div className="alert">{message}</div>}
      <DataState {...users}>
        {users.data?.length === 0 && <p className="empty">Henüz depo çalışanı veya bölge müdürü giriş yapmadı.</p>}
        {users.data?.length > 0 && (
          <table>
            <thead><tr><th>Kişi</th><th>Rol</th><th>Gördüğü yer</th></tr></thead>
            <tbody>
              {users.data.map((u) => (
                <tr key={u.userId}>
                  <td>{u.fullName}</td>
                  <td>{u.roles.map((r) => ROLE_LABELS[r] ?? r).join(', ')}</td>
                  <td>
                    {u.roles.includes('BOLGE_MUDURU') ? (
                      <select value={u.regionId ?? ''} aria-label={`${u.fullName} bölgesi`} onChange={(e) => assign(u, { regionId: Number(e.target.value) || null })}>
                        <option value="">Bölge seçilmedi, hiçbir şubeyi görmez</option>
                        {regions.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
                      </select>
                    ) : (
                      <select value={u.warehouseId ?? ''} aria-label={`${u.fullName} şubesi`} onChange={(e) => assign(u, { warehouseId: Number(e.target.value) || null })}>
                        <option value="">Merkez, hepsini görür</option>
                        {branches.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
                      </select>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </DataState>
    </section>
  );
}

export default function WarehousesPage() {
  const { hasRole } = useAuth();
  const manager = hasRole('YONETICI');
  const canEdit = hasRole('DEPO') || manager;
  const [reload, setReload] = useState(0);
  const refresh = () => setReload((r) => r + 1);
  const list = useApi(() => api.get('/warehouses'), [reload]);
  const regions = useApi(() => api.get('/regions'), [reload]);
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  const save = async (e) => {
    e.preventDefault();
    setMessage(null);
    const branch = form.kind === 'BRANCH';
    const body = { code: form.code, name: form.name, address: form.address || null, kind: form.kind, regionId: branch ? Number(form.regionId) || null : null };
    try {
      if (form.id) await api.put(`/warehouses/${form.id}`, body);
      else await api.post('/warehouses', body);
      setForm(EMPTY);
      setErrors({});
      refresh();
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  const toggle = async (w) => {
    try {
      await api.post(`/warehouses/${w.id}/${w.active ? 'deactivate' : 'activate'}`);
      refresh();
    } catch (err) {
      setMessage(err.message);
    }
  };

  return (
    <>
      <h1>Depolar ve Şubeler</h1>
      {canEdit && (
        <section className="card">
          <h2>{form.id ? `Düzenle: ${form.name}` : 'Yeni depo veya şube'}</h2>
          {message && <div className="alert">{message}</div>}
          <form className="form-grid" onSubmit={save}>
            <Field label="Kod" required error={errors.code}>
              <input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} maxLength={20} />
            </Field>
            <Field label="Ad" required error={errors.name}>
              <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} maxLength={100} />
            </Field>
            <Field label="Tür" required error={errors.kind}>
              <select value={form.kind} onChange={(e) => setForm({ ...form, kind: e.target.value })}>
                {Object.entries(WAREHOUSE_KINDS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </Field>
            {form.kind === 'BRANCH' && (
              <Field label="Bölge" required error={errors.regionId}>
                <select value={form.regionId} onChange={(e) => setForm({ ...form, regionId: e.target.value })}>
                  <option value="">Seçiniz</option>
                  {regions.data?.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
                </select>
              </Field>
            )}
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
                <th>Tür</th>
                <th>Bölge</th>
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
                  <td>{WAREHOUSE_KINDS[w.kind]}</td>
                  <td>{w.regionName ?? '—'}</td>
                  <td>{w.address ?? '—'}</td>
                  <td>{w.active ? 'Aktif' : 'Pasif'}</td>
                  {canEdit && (
                    <td className="actions">
                      <button type="button" className="link-button" onClick={() => setForm({ ...w, address: w.address ?? '', regionId: w.regionId ?? '' })}>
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
      {manager && <Regions regions={regions.data ?? []} onChange={refresh} />}
      {manager && <UserScopes regions={regions.data ?? []} branches={(list.data ?? []).filter((w) => w.kind === 'BRANCH')} />}
    </>
  );
}
