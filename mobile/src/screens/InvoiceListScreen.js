import { useEffect, useState } from 'react';
import { Pressable, Text, View } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { Badge, Card, Empty, ErrorBox, ListItem, Loading, Screen } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { DOCUMENT_KINDS, formatDate, formatMoney, INVOICE_STATUSES } from '../lib/format';
import { colors } from '../theme';

const FILTERS = [['', 'Tümü'], ['DRAFT', 'Taslak'], ['APPROVED', 'Onaylı'], ['ERROR', 'Hatalı']];
const tone = (s) => ({ DRAFT: 'warn', ERROR: 'danger', REJECTED: 'danger', CANCELLED: 'muted', DELIVERED: 'success', ACCEPTED: 'success' }[s] ?? 'info');

export default function InvoiceListScreen({ navigation, route }) {
  const { api } = useAuth();
  const [status, setStatus] = useState(route.params?.status ?? '');
  // Sekme daha önce açıldıysa ekran yeniden kurulmaz; ana sayfadan gelen filtre burada uygulanır
  useEffect(() => {
    if (route.params?.status !== undefined) setStatus(route.params.status);
  }, [route.params]);
  const list = useQuery(() => api.get('/invoices', { status, size: 50 }), [status]);
  return (
    <Screen refreshing={list.refreshing} onRefresh={list.refresh}>
      <View style={{ flexDirection: 'row', gap: 6, marginBottom: 8 }}>
        {FILTERS.map(([k, l]) => (
          <Pressable key={k} onPress={() => setStatus(k)}
            style={{ paddingHorizontal: 12, paddingVertical: 6, borderRadius: 999, borderWidth: 1,
              borderColor: status === k ? colors.accent : colors.border, backgroundColor: status === k ? '#e7eefb' : '#fff' }}>
            <Text style={{ color: status === k ? colors.accent : colors.text }}>{l}</Text>
          </Pressable>
        ))}
      </View>
      <ErrorBox error={list.error} />
      {list.loading ? <Loading /> : (
        <Card>
          {list.data?.items.length === 0 && <Empty text="Fatura yok" />}
          {list.data?.items.map((i) => (
            <ListItem key={i.id} title={`${i.invoiceNo ?? 'Taslak'} · ${i.partyName}`}
              subtitle={`${formatDate(i.issueDate)} · ${i.documentKind ? DOCUMENT_KINDS[i.documentKind] : '—'} · ${formatMoney(i.payableAmount, i.currencyCode)}`}
              right={<Badge text={INVOICE_STATUSES[i.status]} tone={tone(i.status)} />}
              onPress={() => navigation.navigate('InvoiceDetail', { id: i.id, title: i.invoiceNo ?? 'Taslak' })} />
          ))}
        </Card>
      )}
    </Screen>
  );
}
