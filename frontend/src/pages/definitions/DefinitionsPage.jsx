import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useApi } from '../../hooks/useApi.js';

function Table({ columns, rows, rowKey }) {
  return (
    <table>
      <thead>
        <tr>
          {columns.map((c) => (
            <th key={c.key}>{c.label}</th>
          ))}
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r[rowKey]}>
            {columns.map((c) => (
              <td key={c.key}>{c.render ? c.render(r) : r[c.key]}</td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export default function DefinitionsPage() {
  const units = useApi(() => api.get('/definitions/units'));
  const vatRates = useApi(() => api.get('/definitions/vat-rates'));
  const currencies = useApi(() => api.get('/definitions/currencies'));

  return (
    <>
      <h1>Tanımlar</h1>
      <div className="grid">
        <section className="card">
          <h2>Birimler</h2>
          <DataState {...units}>
            <Table
              rowKey="id"
              rows={units.data ?? []}
              columns={[
                { key: 'code', label: 'Kod' },
                { key: 'name', label: 'Ad' },
                { key: 'ublCode', label: 'UBL Kodu' },
              ]}
            />
          </DataState>
        </section>
        <section className="card">
          <h2>KDV Oranları</h2>
          <DataState {...vatRates}>
            <Table
              rowKey="id"
              rows={vatRates.data ?? []}
              columns={[
                { key: 'rate', label: 'Oran', render: (r) => `%${Number(r.rate)}` },
                { key: 'name', label: 'Ad' },
                { key: 'active', label: 'Durum', render: (r) => (r.active ? 'Aktif' : 'Pasif') },
              ]}
            />
          </DataState>
        </section>
        <section className="card">
          <h2>Para Birimleri</h2>
          <DataState {...currencies}>
            <Table
              rowKey="code"
              rows={currencies.data ?? []}
              columns={[
                { key: 'code', label: 'Kod' },
                { key: 'name', label: 'Ad' },
                { key: 'symbol', label: 'Sembol' },
              ]}
            />
          </DataState>
        </section>
      </div>
    </>
  );
}
