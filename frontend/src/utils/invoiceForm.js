// Fatura formunun durumu. Bütün değişiklikler tek yerden geçer; React'ten bağımsız olduğu için ayrıca test edilir.
export const emptyLine = () => ({
  product: null, description: '', quantity: 1, unitId: '', unitPrice: '', discountRate: 0, vatRate: 20,
  withholdingCode: '', withholdingRate: '', exemptionCode: '', despatchLineId: null,
});

export function newInvoice(today) {
  const form = {
    party: null, invoiceType: 'SATIS', profile: '', issueDate: today, dueDate: '', warehouseId: '',
    currencyCode: 'TRY', exchangeRate: '', notes: '', version: null,
  };
  return start(form, [emptyLine()]);
}

/** initial: açıldığı andaki hal. Şimdiki hal ondan farklıysa kaydedilmemiş değişiklik vardır. */
const start = (form, lines) => ({ form, lines, initial: { form, lines } });

const fromInvoice = (inv) => start(
  {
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
  },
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

const patchLine = (state, index, patch) => ({
  ...state, lines: state.lines.map((l, i) => (i === index ? { ...l, ...patch } : l)),
});

export function invoiceReducer(state, action) {
  switch (action.type) {
    case 'load':
      return fromInvoice(action.invoice);
    case 'field':
      return { ...state, form: {
        ...state.form,
        [action.name]: action.value,
        ...(action.name === 'currencyCode' ? { exchangeRate: '' } : {}), // Eski birimin kuru yeni birimde kalmaz
      } };
    case 'line':
      return patchLine(state, action.index, action.patch);
    case 'product': {
      const p = action.product;
      return patchLine(state, action.index, p
        ? { product: p, description: p.name, unitId: p.unitId, unitPrice: p.salesPrice ?? '', vatRate: Number(p.vatRate) }
        : { product: null });
    }
    case 'addLine':
      return { ...state, lines: [...state.lines, emptyLine()] };
    case 'removeLine':
      return { ...state, lines: state.lines.filter((_, i) => i !== action.index) };
    case 'refocus': // içerik aynı kalır; kalemler yeniden çizilir, imleç hedefe gider
      return { ...state, lines: [...state.lines] };
    default:
      throw new Error(`Bilinmeyen işlem: ${action.type}`);
  }
}

/** Sayı kutusu "5", sunucu 5 döndürür; ikisi aynı değerdir. */
const plain = (value) => JSON.stringify(value, (_, v) => (typeof v === 'number' ? String(v) : v ?? null));
const content = ({ form, lines }) => plain([form, lines]);

export const isDirty = (state) => content(state) !== content(state.initial);
