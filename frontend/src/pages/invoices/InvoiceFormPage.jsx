import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../../api/client.js';
import { partyLabel, productLabel, searchParties, searchProducts } from '../../api/lookups.js';
import Field from '../../components/Field.jsx';
import SearchSelect from '../../components/SearchSelect.jsx';
import { useApi } from '../../hooks/useApi.js';
import { formatAmount, fieldErrors, formatMoney } from '../../utils/format.js';
import { localIsoDate } from '../../utils/returnDraft.js';
import { visibleTaxFields } from '../../utils/invoiceLine.js';
import { calculateLine, calculateTotals } from '../../utils/invoiceMath.js';
import { afterLineEnter, withoutBlankTail } from '../../utils/keyboard.js';

const emptyLine = () => ({
  product: null, description: '', quantity: 1, unitId: '', unitPrice: '', discountRate: 0, vatRate: 20,
  withholdingCode: '', withholdingRate: '', exemptionCode: '', despatchLineId: null,
});
const toNull = (v) => (v === '' || v === undefined ? null : v);

/** Satış faturası taslağı. Belge türü (e-Fatura / e-Arşiv) onayda otomatik belirlenir. */
export default function InvoiceFormPage() {
  const { id } = useParams();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const units = useApi(() => api.get('/definitions/units'));
  const vats = useApi(() => api.get('/definitions/vat-rates', { activeOnly: true }));
  const warehouses = useApi(() => api.get('/warehouses'));
  const [form, setForm] = useState({
    party: null, invoiceType: 'SATIS', profile: '', issueDate: localIsoDate(), dueDate: '', warehouseId: '',
    currencyCode: 'TRY', exchangeRate: '', notes: '', version: null,
  });
  const [lines, setLines] = useState([emptyLine()]);
  const [errors, setErrors] = useState({});
  const [message, setMessage] = useState(null);

  useEffect(() => {
    if (!editing) return;
    api
      .get(`/invoices/${id}`)
      .then((inv) => {
        setForm({
          party: { id: inv.partyId, code: inv.partyCode, displayName: inv.partyName },
          invoiceType: inv.invoiceType,
          profile: inv.profile && inv.profile !== 'EARSIVFATURA' ? inv.profile : '',
          issueDate: inv.issueDate,
          dueDate: inv.dueDate ?? '',
          warehouseId: inv.warehouseId ?? '',
          currencyCode: inv.currencyCode,
          exchangeRate: inv.currencyCode === 'TRY' ? '' : inv.exchangeRate,
          notes: inv.notes ?? '',
          version: inv.version,
        });
        setLines(
          inv.lines.map((l) => ({
            product: l.productId ? { id: l.productId, code: l.productCode, name: l.description, unitCode: l.unitCode } : null,
            description: l.description,
            quantity: l.quantity,
            unitId: l.unitId,
            unitPrice: l.unitPrice,
            discountRate: l.discountRate,
            vatRate: Number(l.vatRate),
            withholdingCode: l.withholdingCode ?? '',
            withholdingRate: l.withholdingRate ?? '',
            exemptionCode: l.exemptionCode ?? '',
            despatchLineId: l.despatchLineId,
          })),
        );
      })
      .catch((e) => setMessage(e.message));
  }, [editing, id]);

  // İmleç: kalemlerdeki kutular ref ile tutulur, kalemler çizildikten sonra hedefe gidilir
  const partyBox = useRef(null);
  const boxes = useRef([]);
  const focusTarget = useRef(null);
  const boxRef = (i, field) => (el) => {
    boxes.current[i] = { ...boxes.current[i], [field]: el };
  };
  useEffect(() => {
    const target = focusTarget.current;
    if (!target) return;
    focusTarget.current = null;
    const box = boxes.current[target.line]?.[target.field];
    box?.focus();
    box?.select?.();
  }, [lines]);
  useEffect(() => {
    if (!editing) partyBox.current?.focus();
  }, [editing]);

  const addLine = () => {
    focusTarget.current = { line: lines.length, field: 'product' };
    setLines([...lines, emptyLine()]);
  };
  const onLineKeyDown = (i) => (e) => {
    if (e.key !== 'Enter' || e.ctrlKey || e.target.type !== 'number') return;
    e.preventDefault();
    const target = afterLineEnter(lines, i);
    focusTarget.current = target;
    setLines(target.add ? [...lines, emptyLine()] : [...lines]);
  };
  // Ctrl+Enter her kutudan taslağı kaydeder
  const onFormKeyDown = (e) => {
    if (e.key !== 'Enter' || !e.ctrlKey) return;
    e.preventDefault();
    e.currentTarget.requestSubmit();
  };

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const setLine = (i, patch) => setLines(lines.map((l, idx) => (idx === i ? { ...l, ...patch } : l)));
  const pickProduct = (i, product) => {
    if (product) focusTarget.current = { line: i, field: 'quantity' };
    setLine(i, product
      ? { product, description: product.name, unitId: product.unitId, unitPrice: product.salesPrice ?? '', vatRate: Number(product.vatRate) }
      : { product: null });
  };

  const tevkifat = form.invoiceType === 'TEVKIFAT';
  const istisna = form.invoiceType === 'ISTISNA';
  const totals = useMemo(() => calculateTotals(lines.map((l) => visibleTaxFields(l, form.invoiceType))), [lines, form.invoiceType]);

  const submit = async (e) => {
    e.preventDefault();
    setMessage(null);
    const body = {
      partyId: form.party?.id ?? null,
      invoiceType: form.invoiceType,
      profile: toNull(form.profile),
      issueDate: form.issueDate,
      dueDate: toNull(form.dueDate),
      warehouseId: form.warehouseId ? Number(form.warehouseId) : null,
      currencyCode: form.currencyCode,
      exchangeRate: form.currencyCode === 'TRY' ? null : toNull(form.exchangeRate),
      notes: toNull(form.notes),
      version: form.version,
      lines: withoutBlankTail(lines).map((l) => visibleTaxFields(l, form.invoiceType)).map((l) => ({
        productId: l.product?.id ?? null,
        description: toNull(l.description),
        quantity: Number(l.quantity),
        unitId: l.product ? null : toNull(l.unitId),
        unitPrice: toNull(l.unitPrice),
        discountRate: toNull(l.discountRate),
        vatRate: toNull(l.vatRate),
        withholdingCode: toNull(l.withholdingCode),
        withholdingRate: toNull(l.withholdingRate),
        exemptionCode: toNull(l.exemptionCode),
        despatchLineId: l.despatchLineId,
      })),
    };
    try {
      const saved = editing ? await api.put(`/invoices/${id}`, body) : await api.post('/invoices', body);
      navigate(`/faturalar/${saved.id}`);
    } catch (err) {
      setMessage(err.message);
      setErrors(fieldErrors(err));
    }
  };

  return (
    <form onSubmit={submit} onKeyDown={onFormKeyDown}>
      <div className="page-head">
        <h1>{editing ? 'Fatura taslağını düzenle' : 'Yeni satış faturası'}</h1>
        <div className="actions">
          <Link className="button" to={editing ? `/faturalar/${id}` : '/faturalar'}>
            Vazgeç
          </Link>
          <button type="submit" className="primary">
            Taslağı kaydet
          </button>
        </div>
      </div>
      {message && <div className="alert">{message}</div>}
      <p className="muted">
        Belge türü onayda belirlenir: alıcı e-Fatura mükellefiyse <b>e-Fatura</b>, değilse <b>e-Arşiv</b>.
      </p>

      <section className="card form-grid">
        <Field label="Müşteri" required error={errors.partyId} wide>
          <SearchSelect ref={partyBox} value={form.party} onChange={(party) => setForm({ ...form, party })}
            search={(q) => searchParties(q, 'CUSTOMER')} label={partyLabel} />
        </Field>
        <Field label="Fatura tipi" error={errors.invoiceType}>
          <select value={form.invoiceType} onChange={set('invoiceType')}>
            <option value="SATIS">Satış</option>
            <option value="TEVKIFAT">Tevkifatlı</option>
            <option value="ISTISNA">İstisna</option>
          </select>
        </Field>
        <Field label="e-Fatura senaryosu" error={errors.profile}>
          <select value={form.profile} onChange={set('profile')}>
            <option value="">Varsayılan</option>
            <option value="TEMELFATURA">Temel</option>
            <option value="TICARIFATURA">Ticari (alıcı kabul/ret)</option>
          </select>
        </Field>
        <Field label="Fatura tarihi" required error={errors.issueDate}>
          <input type="date" value={form.issueDate} onChange={set('issueDate')} />
        </Field>
        <Field label="Vade (boşsa cari vadesi)" error={errors.dueDate}>
          <input type="date" value={form.dueDate} onChange={set('dueDate')} />
        </Field>
        <Field label="Depo (stoklu kalem için)" error={errors.warehouseId}>
          <select value={form.warehouseId} onChange={set('warehouseId')}>
            <option value="">—</option>
            {warehouses.data?.filter((w) => w.active).map((w) => (
              <option key={w.id} value={w.id}>
                {w.code}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Para birimi" error={errors.currencyCode}>
          <select value={form.currencyCode} onChange={set('currencyCode')}>
            <option>TRY</option>
            <option>USD</option>
            <option>EUR</option>
          </select>
        </Field>
        {form.currencyCode !== 'TRY' && (
          <Field label="Kur" required error={errors.exchangeRate}>
            <input type="number" step="0.000001" min="0" value={form.exchangeRate} onChange={set('exchangeRate')} />
          </Field>
        )}
        <Field label="Not" error={errors.notes} wide>
          <input value={form.notes} onChange={set('notes')} maxLength={2000} />
        </Field>
      </section>

      <section className="card">
        <div className="page-head">
          <h2>Kalemler</h2>
          <button type="button" onClick={addLine}>
            + Kalem
          </button>
        </div>
        <p className="muted"><small>Klavyeyle: ürünü yazıp <kbd>Enter</kbd> ile seçin, miktarı yazıp <kbd>Enter</kbd> ile yeni kaleme geçin. <kbd>Ctrl</kbd> + <kbd>Enter</kbd> taslağı kaydeder.</small></p>
        {errors.lines && <div className="alert">{errors.lines}</div>}
        {lines.map((l, i) => {
          const c = calculateLine(l);
          const e = (k) => errors[`lines[${i}].${k}`];
          return (
            <div key={i} className="form-grid sub" onKeyDown={onLineKeyDown(i)}>
              <Field label={`Ürün ${i + 1} (boş: serbest satır)`} wide error={e('productId')}>
                <SearchSelect ref={boxRef(i, 'product')} value={l.product} onChange={(p) => pickProduct(i, p)} search={(q) => searchProducts(q)}
                  label={productLabel} disabled={Boolean(l.despatchLineId)} />
              </Field>
              <Field label="Açıklama" error={e('description')} wide>
                <input value={l.description} onChange={(ev) => setLine(i, { description: ev.target.value })} maxLength={500} />
              </Field>
              <Field label="Miktar" required error={e('quantity')}>
                <input ref={boxRef(i, 'quantity')} type="number" step="0.0001" min="0" value={l.quantity} onChange={(ev) => setLine(i, { quantity: ev.target.value })} />
              </Field>
              {!l.product && (
                <Field label="Birim" error={e('unitId')}>
                  <select value={l.unitId} onChange={(ev) => setLine(i, { unitId: ev.target.value })}>
                    <option value="">Seçiniz</option>
                    {units.data?.map((u) => (
                      <option key={u.id} value={u.id}>
                        {u.code}
                      </option>
                    ))}
                  </select>
                </Field>
              )}
              <Field label="Birim fiyat" error={e('unitPrice')}>
                <input type="number" step="0.0001" min="0" value={l.unitPrice} onChange={(ev) => setLine(i, { unitPrice: ev.target.value })} />
              </Field>
              <Field label="İskonto %" error={e('discountRate')}>
                <input type="number" step="0.01" min="0" max="100" value={l.discountRate} onChange={(ev) => setLine(i, { discountRate: ev.target.value })} />
              </Field>
              <Field label="KDV %" error={e('vatRate')}>
                <select value={l.vatRate} onChange={(ev) => setLine(i, { vatRate: Number(ev.target.value) })}>
                  {vats.data?.map((v) => (
                    <option key={v.id} value={Number(v.rate)}>
                      %{Number(v.rate)}
                    </option>
                  ))}
                </select>
              </Field>
              {tevkifat && (
                <>
                  <Field label="Tevkifat kodu" error={e('withholdingCode')}>
                    <input value={l.withholdingCode} onChange={(ev) => setLine(i, { withholdingCode: ev.target.value })} placeholder="ör. 602" />
                  </Field>
                  <Field label="Tevkifat %" error={e('withholdingRate')}>
                    <input type="number" min="0" max="100" value={l.withholdingRate} onChange={(ev) => setLine(i, { withholdingRate: ev.target.value })} placeholder="ör. 50" />
                  </Field>
                </>
              )}
              {(istisna || Number(l.vatRate) === 0) && (
                <Field label="İstisna kodu" error={e('exemptionCode')}>
                  <input value={l.exemptionCode} onChange={(ev) => setLine(i, { exemptionCode: ev.target.value })} placeholder={istisna ? 'ör. 301' : '351'} />
                </Field>
              )}
              <div className="line-total">
                <small className="muted">Tutar</small>
                <b>{formatMoney(c.net)}</b>
                <small className="muted">KDV {formatMoney(c.vat)}</small>
              </div>
              {!l.despatchLineId && (
                <button type="button" className="link-button danger" onClick={() => setLines(lines.filter((_, idx) => idx !== i))}>
                  Kaldır
                </button>
              )}
            </div>
          );
        })}
      </section>

      <section className="card totals">
        <dl className="dl">
          <dt>Mal/hizmet toplamı</dt>
          <dd className="num">{formatMoney(totals.gross)}</dd>
          <dt>İskonto</dt>
          <dd className="num">{formatMoney(totals.discount)}</dd>
          <dt>KDV matrahı</dt>
          <dd className="num">{formatMoney(totals.net)}</dd>
          <dt>KDV</dt>
          <dd className="num">{formatMoney(totals.vat)}</dd>
          {totals.withholding > 0 && (
            <>
              <dt>Tevkifat</dt>
              <dd className="num">−{formatMoney(totals.withholding)}</dd>
            </>
          )}
          <dt>
            <b>Ödenecek</b>
          </dt>
          <dd className="num">
            <b>
              {formatAmount(totals.payable, form.currencyCode)}
            </b>
          </dd>
        </dl>
        <small className="muted">Önizleme; kesin tutarlar kaydedilince sunucuda hesaplanır.</small>
      </section>
    </form>
  );
}
