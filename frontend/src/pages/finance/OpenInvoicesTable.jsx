import { formatAmount, formatDate, formatMoney, INVOICE_TYPES } from '../../utils/format.js';

/** Açık faturalar; amounts verilirse her satıra kapama tutarı girilebilir. */
export default function OpenInvoicesTable({ rows, amounts, onChange }) {
  if (!rows?.length) return <p className="muted">Açık fatura yok.</p>;
  return (
    <table>
      <thead>
        <tr>
          <th>Fatura</th>
          <th>Tip</th>
          <th>Tarih</th>
          <th>Vade</th>
          <th className="num">Tutar</th>
          <th className="num">Açık</th>
          {amounts && <th className="num">Kapanacak</th>}
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r.invoiceId}>
            <td>{r.invoiceNo}</td>
            <td>{INVOICE_TYPES[r.invoiceType] ?? r.invoiceType}</td>
            <td>{formatDate(r.issueDate)}</td>
            <td className={r.overdueDays > 0 ? 'debt' : ''}>
              {formatDate(r.dueDate)} {r.overdueDays > 0 && `(${r.overdueDays} gün geçti)`}
            </td>
            <td className="num">
              {formatAmount(r.payableAmount, r.currencyCode)}
            </td>
            <td className="num">{formatMoney(r.openAmount)}</td>
            {amounts && (
              <td className="num">
                <input type="number" min="0" step="0.01" max={r.openAmount} value={amounts[r.invoiceId] ?? ''}
                  onChange={(e) => onChange({ ...amounts, [r.invoiceId]: e.target.value })} style={{ width: 120 }} />
              </td>
            )}
          </tr>
        ))}
      </tbody>
    </table>
  );
}
