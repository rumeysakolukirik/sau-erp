import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import Field from '../../components/Field.jsx';
import Skeleton from '../../components/Skeleton.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { taxIdError } from '../../utils/taxId.js';
import { toast } from '../../utils/toast.js';

const EMPTY = {
  code: '',
  partyRole: 'CUSTOMER',
  legalType: 'CORPORATE',
  title: '',
  firstName: '',
  lastName: '',
  taxId: '',
  taxOffice: '',
  currencyCode: 'TRY',
  paymentTermDays: 0,
  riskLimit: '',
  email: '',
  phone: '',
  notes: '',
  addresses: [],
  contacts: [],
  version: null,
};

const emptyAddress = () => ({ addressType: 'BILLING', addressLine: '', district: '', city: '', postalCode: '', countryCode: 'TR', isDefault: false });
const emptyContact = () => ({ fullName: '', jobTitle: '', phone: '', email: '' });
const blankToNull = (v) => (v === '' || v === undefined ? null : v);

/** Cari oluşturma ve düzenleme (aynı form). */
export default function PartyFormPage() {
  const { id } = useParams();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const { hasRole } = useAuth();
  const salesOnly = hasRole('SATIS') && !hasRole('MUHASEBE') && !hasRole('YONETICI');

  const [searchParams] = useSearchParams();
  // Gelen kutusundan "Tedarikçi kartı oluştur": VKN, unvan ve tür önceden doldurulur
  const [form, setForm] = useState(() => editing ? EMPTY : {
    ...EMPTY,
    partyRole: searchParams.get('role') ?? EMPTY.partyRole,
    taxId: searchParams.get('taxId') ?? '',
    title: searchParams.get('title') ?? '',
    legalType: (searchParams.get('taxId') ?? '').length === 11 ? 'INDIVIDUAL' : 'CORPORATE',
  });
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(editing);

  useEffect(() => {
    if (!editing) return;
    api
      .get(`/parties/${id}`)
      .then((p) =>
        setForm({
          // Yalnızca formun alanları alınır (bakiye, tarih vb. geri gönderilmez)
          ...Object.fromEntries(Object.keys(EMPTY).map((k) => [k, p[k] ?? ''])),
          riskLimit: p.riskLimit ?? '',
          addresses: p.addresses.map(({ id: _ignored, ...a }) => ({ ...a, district: a.district ?? '', postalCode: a.postalCode ?? '' })),
          contacts: p.contacts.map(({ id: _ignored, ...c }) => ({ ...c, jobTitle: c.jobTitle ?? '', phone: c.phone ?? '', email: c.email ?? '' })),
          version: p.version,
        }),
      )
      .catch((e) => setMessage(e.message))
      .finally(() => setLoading(false));
  }, [editing, id]);

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.type === 'checkbox' ? e.target.checked : e.target.value });
  const setItem = (list, index, key) => (e) => {
    const items = [...form[list]];
    items[index] = { ...items[index], [key]: e.target.type === 'checkbox' ? e.target.checked : e.target.value };
    setForm({ ...form, [list]: items });
  };
  const removeItem = (list, index) => setForm({ ...form, [list]: form[list].filter((_, i) => i !== index) });

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    const clientErrors = {};
    const taxError = taxIdError(form.legalType, form.taxId);
    if (taxError) clientErrors.taxId = taxError;
    if (form.legalType === 'CORPORATE' && !form.title.trim()) clientErrors.title = 'Unvan zorunludur';
    if (form.legalType === 'INDIVIDUAL' && !form.firstName.trim()) clientErrors.firstName = 'Ad zorunludur';
    if (form.legalType === 'INDIVIDUAL' && !form.lastName.trim()) clientErrors.lastName = 'Soyad zorunludur';
    setErrors(clientErrors);
    if (Object.keys(clientErrors).length) return;

    const body = {
      ...form,
      title: blankToNull(form.title),
      firstName: blankToNull(form.firstName),
      lastName: blankToNull(form.lastName),
      taxOffice: blankToNull(form.taxOffice),
      email: blankToNull(form.email),
      phone: blankToNull(form.phone),
      notes: blankToNull(form.notes),
      riskLimit: blankToNull(form.riskLimit),
      paymentTermDays: Number(form.paymentTermDays) || 0,
      addresses: form.addresses.map((a) => ({ ...a, district: blankToNull(a.district), postalCode: blankToNull(a.postalCode) })),
      contacts: form.contacts.map((c) => ({ ...c, jobTitle: blankToNull(c.jobTitle), phone: blankToNull(c.phone), email: blankToNull(c.email) })),
    };
    setSaving(true);
    try {
      const saved = editing ? await api.put(`/parties/${id}`, body) : await api.post('/parties', body);
      toast('Cari kaydedildi');
      navigate(`/cari/${saved.id}`);
    } catch (err) {
      setMessage(err.message);
      setErrors(Object.fromEntries((err.details ?? []).map((d) => [d.field, d.message])));
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <Skeleton title />;

  return (
    <form onSubmit={submit}>
      <div className="page-head">
        <h1>{editing ? `Cari düzenle: ${form.code}` : 'Yeni cari'}</h1>
        <div className="actions">
          <Link className="button" to={editing ? `/cari/${id}` : '/cari'}>
            Vazgeç
          </Link>
          <button type="submit" className="primary" disabled={saving}>
            {saving ? 'Kaydediliyor…' : 'Kaydet'}
          </button>
        </div>
      </div>
      {message && <div className="alert">{message}</div>}

      <section className="card form-grid">
        <h2 className="wide">Kimlik</h2>
        <Field label="Cari kodu" required error={errors.code}>
          <input value={form.code} onChange={set('code')} maxLength={30} />
        </Field>
        <Field label="Cari türü" required error={errors.partyRole}>
          <select value={form.partyRole} onChange={set('partyRole')} disabled={salesOnly}>
            <option value="CUSTOMER">Müşteri</option>
            <option value="SUPPLIER">Tedarikçi</option>
            <option value="BOTH">Müşteri + Tedarikçi</option>
          </select>
        </Field>
        <Field label="Kişi türü" required error={errors.legalType}>
          <select value={form.legalType} onChange={set('legalType')}>
            <option value="CORPORATE">Tüzel kişi (VKN)</option>
            <option value="INDIVIDUAL">Gerçek kişi (TCKN)</option>
          </select>
        </Field>
        {form.legalType === 'CORPORATE' ? (
          <Field label="Unvan" required error={errors.title} wide>
            <input value={form.title} onChange={set('title')} maxLength={250} />
          </Field>
        ) : (
          <>
            <Field label="Ad" required error={errors.firstName}>
              <input value={form.firstName} onChange={set('firstName')} maxLength={100} />
            </Field>
            <Field label="Soyad" required error={errors.lastName}>
              <input value={form.lastName} onChange={set('lastName')} maxLength={100} />
            </Field>
          </>
        )}
        <Field label={form.legalType === 'CORPORATE' ? 'VKN' : 'TCKN'} required error={errors.taxId}>
          <input value={form.taxId} onChange={set('taxId')} inputMode="numeric" maxLength={14} />
        </Field>
        <Field label="Vergi dairesi" error={errors.taxOffice}>
          <input value={form.taxOffice} onChange={set('taxOffice')} maxLength={100} />
        </Field>
      </section>

      <section className="card form-grid">
        <h2 className="wide">Ticari bilgiler</h2>
        <Field label="Para birimi" error={errors.currencyCode}>
          <select value={form.currencyCode} onChange={set('currencyCode')}>
            <option value="TRY">TRY</option>
            <option value="USD">USD</option>
            <option value="EUR">EUR</option>
          </select>
        </Field>
        <Field label="Vade (gün)" error={errors.paymentTermDays}>
          <input type="number" min="0" max="365" value={form.paymentTermDays} onChange={set('paymentTermDays')} />
        </Field>
        <Field label="Risk limiti (TL)" error={errors.riskLimit}>
          <input
            type="number"
            min="0"
            step="0.01"
            value={form.riskLimit}
            onChange={set('riskLimit')}
            disabled={!hasRole('YONETICI')}
            title={hasRole('YONETICI') ? '' : 'Yalnızca yönetici değiştirebilir'}
          />
        </Field>
        <Field label="E-posta" error={errors.email}>
          <input type="email" value={form.email} onChange={set('email')} />
        </Field>
        <Field label="Telefon" error={errors.phone}>
          <input value={form.phone} onChange={set('phone')} maxLength={30} />
        </Field>
        <Field label="Notlar" error={errors.notes} wide>
          <textarea rows={2} value={form.notes} onChange={set('notes')} />
        </Field>
      </section>

      <section className="card">
        <div className="page-head">
          <h2>Adresler</h2>
          <button type="button" onClick={() => setForm({ ...form, addresses: [...form.addresses, emptyAddress()] })}>
            + Adres
          </button>
        </div>
        {errors.addresses && <div className="alert">{errors.addresses}</div>}
        {form.addresses.map((a, i) => (
          <div key={i} className="form-grid sub">
            <Field label="Tür">
              <select value={a.addressType} onChange={setItem('addresses', i, 'addressType')}>
                <option value="BILLING">Fatura</option>
                <option value="SHIPPING">Sevk</option>
              </select>
            </Field>
            <Field label="Adres" required wide error={errors[`addresses[${i}].addressLine`]}>
              <input value={a.addressLine} onChange={setItem('addresses', i, 'addressLine')} maxLength={500} />
            </Field>
            <Field label="İlçe">
              <input value={a.district} onChange={setItem('addresses', i, 'district')} />
            </Field>
            <Field label="İl" required error={errors[`addresses[${i}].city`]}>
              <input value={a.city} onChange={setItem('addresses', i, 'city')} />
            </Field>
            <Field label="Posta kodu">
              <input value={a.postalCode} onChange={setItem('addresses', i, 'postalCode')} maxLength={10} />
            </Field>
            <label className="check">
              <input type="checkbox" checked={a.isDefault} onChange={setItem('addresses', i, 'isDefault')} /> Varsayılan
            </label>
            <button type="button" className="link-button danger" onClick={() => removeItem('addresses', i)}>
              Kaldır
            </button>
          </div>
        ))}
      </section>

      <section className="card">
        <div className="page-head">
          <h2>İletişim kişileri</h2>
          <button type="button" onClick={() => setForm({ ...form, contacts: [...form.contacts, emptyContact()] })}>
            + Kişi
          </button>
        </div>
        {form.contacts.map((c, i) => (
          <div key={i} className="form-grid sub">
            <Field label="Ad soyad" required error={errors[`contacts[${i}].fullName`]}>
              <input value={c.fullName} onChange={setItem('contacts', i, 'fullName')} />
            </Field>
            <Field label="Görev">
              <input value={c.jobTitle} onChange={setItem('contacts', i, 'jobTitle')} />
            </Field>
            <Field label="Telefon">
              <input value={c.phone} onChange={setItem('contacts', i, 'phone')} />
            </Field>
            <Field label="E-posta" error={errors[`contacts[${i}].email`]}>
              <input type="email" value={c.email} onChange={setItem('contacts', i, 'email')} />
            </Field>
            <button type="button" className="link-button danger" onClick={() => removeItem('contacts', i)}>
              Kaldır
            </button>
          </div>
        ))}
      </section>
    </form>
  );
}
