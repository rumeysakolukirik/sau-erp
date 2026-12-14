import { Text } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { Badge, Card, ErrorBox, Loading, Row, Screen } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { DOCUMENT_KINDS, formatDate, formatMoney, formatQty, INVOICE_STATUSES } from '../lib/format';
import { colors } from '../theme';

export default function InvoiceDetailScreen({ route }) {
  const { api } = useAuth();
  const inv = useQuery(() => api.get(`/invoices/${route.params.id}`), [route.params.id]);
  const d = inv.data;
  if (inv.loading) return <Loading />;
  return (
    <Screen refreshing={inv.refreshing} onRefresh={inv.refresh}>
      <ErrorBox error={inv.error} />
      {d && (
        <>
          <Card title={d.invoiceNo ?? 'Fatura taslağı'} right={<Badge text={INVOICE_STATUSES[d.status]} />}>
            <Row label="Müşteri" value={d.partyName} />
            <Row label="Belge" value={d.documentKind ? `${DOCUMENT_KINDS[d.documentKind]} · ${d.profile}` : 'Onayda belirlenecek'} />
            <Row label="Tarih / vade" value={`${formatDate(d.issueDate)} · ${formatDate(d.dueDate)}`} />
            {d.ettn ? <Row label="ETTN" value={d.ettn} /> : null}
          </Card>
          <Card title="Tutarlar">
            <Row label="Mal/hizmet" value={formatMoney(d.lineExtensionAmount)} />
            <Row label="İskonto" value={formatMoney(d.discountTotal)} />
            <Row label="KDV" value={formatMoney(d.vatTotal)} />
            {Number(d.withholdingTotal) > 0 && <Row label="Tevkifat" value={`-${formatMoney(d.withholdingTotal)}`} />}
            <Row label="Ödenecek" value={formatMoney(d.payableAmount, d.currencyCode)} />
          </Card>
          <Card title="Kalemler">
            {d.lines.map((l) => (
              <Row key={l.id} label={`${l.description} (${formatQty(l.quantity)} ${l.unitCode ?? ''})`} value={formatMoney(l.lineAmount)} />
            ))}
          </Card>
          <Card title="Durum tarihçesi">
            {d.history.map((h, i) => (
              <Text key={i} style={{ color: colors.text, marginBottom: 6 }}>
                {INVOICE_STATUSES[h.toStatus]} <Text style={{ color: colors.muted }}>· {new Date(h.changedAt).toLocaleString('tr-TR')}</Text>
                {h.note ? `\n${h.note}` : ''}
              </Text>
            ))}
          </Card>
        </>
      )}
    </Screen>
  );
}
