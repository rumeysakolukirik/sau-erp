import { useAuth } from '../auth/AuthContext';
import { Button, Card, Empty, ErrorBox, Loading, Row, Screen } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { formatDate, formatMoney } from '../lib/format';
import { can } from '../lib/roles';

export default function PartyDetailScreen({ route, navigation }) {
  const { api, user } = useAuth();
  const { id } = route.params;
  const party = useQuery(() => api.get(`/parties/${id}`), [id]);
  const finance = ['YONETICI', 'MUHASEBE', 'SATIS'].some((r) => user.roles.includes(r));   // depo bakiye görmez (BR-28)
  const open = useQuery(() => (finance ? api.get(`/parties/${id}/open-invoices`, { direction: 'COLLECTION' }) : Promise.resolve([])), [id, finance]);
  const p = party.data;
  const refresh = () => { party.refresh(); open.refresh(); };

  if (party.loading) return <Loading />;
  return (
    <Screen refreshing={party.refreshing} onRefresh={refresh}>
      <ErrorBox error={party.error} />
      {p && (
        <>
          <Card title={p.displayName}>
            <Row label="Kod" value={p.code} />
            <Row label={p.legalType === 'CORPORATE' ? 'VKN' : 'TCKN'} value={p.taxId} />
            <Row label="e-Fatura" value={p.eInvoiceRegistered ? 'Mükellef' : 'Mükellef değil'} />
            <Row label="Telefon" value={p.phone} />
            <Row label="E-posta" value={p.email} />
          </Card>
          {p.balance && <Card title="Bakiye ve risk (TL)">
            <Row label="Bakiye" value={formatMoney(p.balance.balance)} tone={Number(p.balance.balance) > 0 ? 'danger' : undefined} />
            <Row label="Vadesi geçmiş" value={formatMoney(p.balance.overdue)} tone={Number(p.balance.overdue) > 0 ? 'danger' : undefined} />
            <Row label="Çek/senet riski" value={formatMoney(p.balance.chequeRisk)} />
            <Row label="Risk limiti" value={p.balance.riskLimit === null || p.balance.riskLimit === undefined ? 'Tanımsız' : formatMoney(p.balance.riskLimit)} />
            <Row label="Kullanılabilir risk" value={p.balance.availableRisk === null || p.balance.availableRisk === undefined ? '—' : formatMoney(p.balance.availableRisk)}
              tone={p.balance.riskExceeded ? 'danger' : undefined} />
          </Card>}
          {finance && <Card title="Açık faturalar">
            <ErrorBox error={open.error} />
            {open.data?.length === 0 && <Empty text="Açık fatura yok" />}
            {open.data?.map((i) => (
              <Row key={i.invoiceId} label={`${i.invoiceNo} · vade ${formatDate(i.dueDate)}`}
                value={formatMoney(i.openAmount, i.currencyCode)} tone={i.overdueDays > 0 ? 'danger' : undefined} />
            ))}
          </Card>}
          {can.collect(user) && p.active && (
            <Button title="Tahsilat al" onPress={() => navigation.navigate('Collection', { partyId: p.id, partyName: p.displayName })} />
          )}
        </>
      )}
    </Screen>
  );
}
