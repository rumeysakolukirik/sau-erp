import { api } from '../../api/client.js';
import DataState from '../../components/DataState.jsx';
import { useAuth } from '../../context/AuthContext.jsx';
import { useApi } from '../../hooks/useApi.js';
import CompanyCard from './CompanyCard.jsx';
import DefinitionCard from './DefinitionCard.jsx';

const UNIT_FIELDS = [
  { key: 'code', label: 'Kod', max: 10, lockable: true },
  { key: 'name', label: 'Ad', max: 50 },
  { key: 'ublCode', label: 'UBL kodu', max: 5, lockable: true },
];
const VAT_FIELDS = [
  { key: 'rate', label: 'Oran (%)', type: 'number', lockable: true, render: (r) => `%${Number(r.rate)}` },
  { key: 'name', label: 'Ad', max: 50 },
];

/** Tanımlar (TAN-01..03): herkes görür, yalnızca yönetici değiştirir. */
export default function DefinitionsPage() {
  const { hasRole } = useAuth();
  const canEdit = hasRole('YONETICI');
  const currencies = useApi(() => api.get('/definitions/currencies'));

  return (
    <>
      <h1>Tanımlar</h1>
      {!canEdit && <div className="info">Tanımları yalnızca yönetici değiştirebilir.</div>}
      <CompanyCard canEdit={canEdit} />
      <DefinitionCard title="Birimler" path="/definitions/units" kind="unit" fields={UNIT_FIELDS} canEdit={canEdit} />
      <DefinitionCard title="KDV Oranları" path="/definitions/vat-rates" kind="vat" fields={VAT_FIELDS} canEdit={canEdit} />
      <section className="card">
        <h2>Para Birimleri</h2>
        <DataState {...currencies}>
          <table>
            <thead><tr><th>Kod</th><th>Ad</th><th>Sembol</th></tr></thead>
            <tbody>
              {currencies.data?.map((c) => <tr key={c.code}><td>{c.code}</td><td>{c.name}</td><td>{c.symbol}</td></tr>)}
            </tbody>
          </table>
        </DataState>
      </section>
    </>
  );
}
