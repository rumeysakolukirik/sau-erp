import { useAuth } from '../auth/AuthContext';
import { Card, Empty, ErrorBox, Loading, Row, Screen } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { formatMoney, formatQty } from '../lib/format';

export default function ProductDetailScreen({ route }) {
  const { api } = useAuth();
  const product = useQuery(() => api.get(`/products/${route.params.id}`), [route.params.id]);
  const p = product.data;
  if (product.loading) return <Loading />;
  return (
    <Screen refreshing={product.refreshing} onRefresh={product.refresh}>
      <ErrorBox error={product.error} />
      {p && (
        <>
          <Card title={p.name}>
            <Row label="Kod" value={p.code} />
            <Row label="Barkod" value={p.barcode} />
            <Row label="Birim / KDV" value={`${p.unitCode} · %${Number(p.vatRate)}`} />
            <Row label="Satış fiyatı" value={formatMoney(p.salesPrice, p.currencyCode)} />
          </Card>
          {p.trackStock ? (
            <Card title="Stok">
              <Row label="Toplam" value={`${formatQty(p.totalQuantity)} ${p.unitCode}`} tone={p.belowMinimum ? 'danger' : undefined} />
              <Row label="Minimum" value={p.minStock === null || p.minStock === undefined ? 'Tanımsız' : formatQty(p.minStock)} />
              {p.stock.length === 0 && <Empty text="Hiçbir depoda stok yok" />}
              {p.stock.map((s) => <Row key={s.warehouseId} label={`${s.warehouseCode} · ${s.warehouseName}`} value={formatQty(s.quantity)} />)}
            </Card>
          ) : (
            <Card><Empty text="Bu ürün için stok takibi yapılmıyor" /></Card>
          )}
        </>
      )}
    </Screen>
  );
}
