import { Text, View } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { Badge, Button, Card, ErrorBox, ListItem, Screen } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { can, has } from '../lib/roles';
import { colors } from '../theme';

/** Ana sayfa: rolüne göre bekleyen işler (gelen fatura, yönetici onayı, taslak fatura, kritik stok). */
export default function HomeScreen({ navigation }) {
  const { user, api, signOut } = useAuth();
  const summary = useQuery(async () => {
    const tasks = {};
    const jobs = [];
    if (can.seeInbox(user)) {
      jobs.push(api.get('/inbox', { openOnly: true, size: 1 }).then((r) => { tasks.inbox = r.totalItems; }));
    }
    if (has(user, 'YONETICI')) {
      jobs.push(api.get('/inbox', { status: 'PENDING_APPROVAL', size: 1 }).then((r) => { tasks.approvals = r.totalItems; }));
    }
    if (can.seeInvoices(user)) {
      jobs.push(api.get('/invoices', { status: 'DRAFT', size: 1 }).then((r) => { tasks.drafts = r.totalItems; }));
    }
    jobs.push(api.get('/stock/below-minimum').then((r) => { tasks.belowMin = r.length; }));
    await Promise.all(jobs);
    return tasks;
  }, [user?.id]);
  const t = summary.data ?? {};

  return (
    <Screen refreshing={summary.refreshing} onRefresh={summary.refresh}>
      <Card>
        <Text style={{ fontSize: 18, fontWeight: '700', color: colors.text }}>Merhaba, {user.fullName}</Text>
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginTop: 8 }}>
          {user.roles.map((r) => <Badge key={r} text={r} />)}
        </View>
      </Card>
      <ErrorBox error={summary.error} />
      <Card title="Bekleyen işler">
        {has(user, 'YONETICI') && (
          <ListItem title="Yönetici onayı bekleyen faturalar" subtitle="Onay limitini aşan gelen faturalar"
            right={<Badge text={String(t.approvals ?? '…')} tone={t.approvals ? 'warn' : 'muted'} />}
            onPress={() => navigation.navigate('InboxTab', { screen: 'InboxList', params: { status: 'PENDING_APPROVAL' } })} />
        )}
        {can.seeInbox(user) && (
          <ListItem title="Açık gelen faturalar" subtitle="İnceleme ve kabul/ret bekleyenler"
            right={<Badge text={String(t.inbox ?? '…')} tone={t.inbox ? 'info' : 'muted'} />}
            onPress={() => navigation.navigate('InboxTab', { screen: 'InboxList' })} />
        )}
        {can.seeInvoices(user) && (
          <ListItem title="Taslak satış faturaları" subtitle="Onaylanmayı bekliyor"
            right={<Badge text={String(t.drafts ?? '…')} tone="muted" />}
            onPress={() => navigation.navigate('InvoiceTab', { screen: 'InvoiceList', params: { status: 'DRAFT' } })} />
        )}
        <ListItem title="Minimum stok altındaki ürünler" subtitle="Tüm depolar toplamı"
          right={<Badge text={String(t.belowMin ?? '…')} tone={t.belowMin ? 'danger' : 'muted'} />}
          onPress={() => navigation.navigate('StockTab', { screen: 'ProductList', params: { belowMin: true } })} />
      </Card>
      <Button title="Çıkış yap" kind="secondary" onPress={signOut} />
    </Screen>
  );
}
