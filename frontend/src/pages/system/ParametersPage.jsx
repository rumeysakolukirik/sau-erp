import { Fragment, useState } from 'react';
import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import Field from '../../components/Field.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import { fieldErrors, formatDate, formatParameter, PROFILES } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';
import { toast } from '../../utils/toast.js';

function ValueInput({ parameter: p, value, onChange }) {
  if (p.valueType === 'BOOLEAN') {
    return (
      <select value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="true">Açık</option>
        <option value="false">Kapalı</option>
      </select>
    );
  }
  if (p.valueType === 'CHOICE') {
    return (
      <select value={value} onChange={(e) => onChange(e.target.value)}>
        {p.choices.map((c) => <option key={c} value={c}>{PROFILES[c] ?? c}</option>)}
      </select>
    );
  }
  if (p.valueType === 'INTEGER' || p.valueType === 'DECIMAL') {
    return <input type="number" step={p.valueType === 'INTEGER' ? 1 : 0.01} min={p.minValue} max={p.maxValue} value={value}
      onChange={(e) => onChange(e.target.value)} />;
  }
  return <input value={value} onChange={(e) => onChange(e.target.value)} />;
}

function Editor({ parameter: p, onSaved, onClose }) {
  const today = localIsoDate();
  const [form, setForm] = useState({ value: p.value, validFrom: today, note: '' });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  const save = async (e) => {
    e.preventDefault();
    setMessage(null);
    setErrors({});
    try {
      await api.put(`/parameters/${p.key}`, { value: String(form.value), validFrom: form.validFrom || null, note: form.note || null });
      toast('Parametre kaydedildi');
      onSaved();
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  return (
    <form className="form-grid" onSubmit={save} noValidate>
      {message && <div className="alert wide" role="alert">{message}</div>}
      <Field label="Yeni değer" required error={errors.value}>
        <ValueInput parameter={p} value={form.value} onChange={(value) => setForm({ ...form, value })} />
      </Field>
      <Field label="Geçerlilik başlangıcı" error={errors.validFrom}>
        <input type="date" min={today} value={form.validFrom} onChange={(e) => setForm({ ...form, validFrom: e.target.value })} />
      </Field>
      <Field label="Değişiklik nedeni" error={errors.note}>
        <input value={form.note} maxLength={300} onChange={(e) => setForm({ ...form, note: e.target.value })} />
      </Field>
      <div className="actions">
        <button type="submit" className="primary">Kaydet</button>
        <button type="button" onClick={onClose}>Vazgeç</button>
      </div>
    </form>
  );
}

function History({ parameter: p }) {
  const history = useApi(() => api.get(`/parameters/${p.key}/history`), [p.key]);
  return (
    <DataState {...history}>
      <ul className="timeline">
        {history.data?.map((h) => (
          <li key={h.id}>
            <b>{formatParameter(p.valueType, h.value)}</b>{' '}
            <span className="muted">
              {formatDate(h.validFrom)} tarihinden itibaren · {h.changedByName ?? 'Kurulum'}, {new Date(h.changedAt).toLocaleString('tr-TR')}
              {h.note && ` · ${h.note}`}
            </span>
          </li>
        ))}
      </ul>
    </DataState>
  );
}

/** Parametre Merkezi (PRM-01, PRM-02): değerleri yönetici değiştirir, muhasebe görür. */
export default function ParametersPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole('YONETICI');
  const [reload, setReload] = useState(0);
  const [open, setOpen] = useState(null);   // {key, mode: 'edit' | 'history'}
  const list = useApi(() => api.get('/parameters'), [reload]);
  const groups = [...new Set((list.data ?? []).map((p) => p.group))];
  const toggle = (key, mode) => setOpen(open?.key === key && open.mode === mode ? null : { key, mode });

  return (
    <>
      <div className="page-head">
        <h1>Parametre Merkezi</h1>
        <span className="muted">Eski belgeler, kendi tarihlerinde geçerli olan değerle değerlendirilir</span>
      </div>
      {!canEdit && <div className="info">Değerleri yalnızca yönetici değiştirebilir.</div>}
      <DataState loading={list.loading && !list.data} error={list.error}>
        {groups.map((group) => (
          <section key={group} className="card">
            <h2>{group}</h2>
            <table className="parameters">
              <tbody>
                {list.data.filter((p) => p.group === group).map((p) => (
                  <Fragment key={p.key}>
                    <tr>
                      <td>
                        <b>{p.label}</b>
                        <div className="muted"><small>{p.description}</small></div>
                      </td>
                      <td>
                        <b>{formatParameter(p.valueType, p.value)}</b>
                        {p.scheduledFrom && (
                          <div className="warn-text"><small>{formatDate(p.scheduledFrom)}: {formatParameter(p.valueType, p.scheduledValue)}</small></div>
                        )}
                      </td>
                      <td>
                        <div className="actions end">
                          {canEdit && <button type="button" className="link-button" onClick={() => toggle(p.key, 'edit')}>Değiştir</button>}
                          <button type="button" className="link-button" onClick={() => toggle(p.key, 'history')}>Geçmiş</button>
                        </div>
                      </td>
                    </tr>
                    {open?.key === p.key && (
                      <tr className="detail-row">
                        <td colSpan={3}>
                          {open.mode === 'edit'
                            ? <Editor key={p.key} parameter={p} onClose={() => setOpen(null)} onSaved={() => { setOpen(null); setReload((r) => r + 1); }} />
                            : <History parameter={p} />}
                        </td>
                      </tr>
                    )}
                  </Fragment>
                ))}
              </tbody>
            </table>
          </section>
        ))}
      </DataState>
    </>
  );
}
