import { useAuth } from '../auth/AuthContext';
import { Badge, Button, Card, Empty, ErrorBox, ListItem, Loading, Screen } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { formatMoney, INBOX_STATUSES } from '../lib/format';

/** Açık gelen faturalar; yanıt süresi yaklaşanlar önce (sunucu sıralar). */
export default function InboxListScreen({ navigation, route }) {
  const { api } = useAuth();
  const status = route.params?.status;
  const list = useQuery(() => api.get('/inbox', { openOnly: true, status, size: 50 }), [status]);
  return (
    <Screen refreshing={list.refreshing} onRefresh={list.refresh}>
      {status && (
        <Button title="Tüm açık faturaları göster" kind="secondary" onPress={() => navigation.setParams({ status: undefined })} />
      )}
      <ErrorBox error={list.error} />
      {list.loading ? <Loading /> : (
        <Card title={status === 'PENDING_APPROVAL' ? 'Yönetici onayı bekleyenler' : 'Açık gelen faturalar'}>
          {list.data?.items.length === 0 && <Empty text="Bekleyen belge yok" />}
          {list.data?.items.map((d) => (
            <ListItem key={d.id} title={`${d.invoiceNo} · ${d.senderTitle ?? d.senderTaxId}`}
              subtitle={`${formatMoney(d.payableAmount, d.currencyCode)}${d.daysLeft !== null && d.daysLeft !== undefined ? ` · yanıt için ${d.daysLeft} gün` : ''}${d.failedChecks ? ` · ${d.failedChecks} kontrol hatası` : ''}`}
              right={<Badge text={INBOX_STATUSES[d.status]} tone={d.status === 'PENDING_APPROVAL' ? 'warn' : d.failedChecks ? 'danger' : 'info'} />}
              onPress={() => navigation.navigate('InboxDetail', { id: d.id, title: d.invoiceNo })} />
          ))}
        </Card>
      )}
    </Screen>
  );
}
