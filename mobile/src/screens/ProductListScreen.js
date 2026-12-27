import { useState } from 'react';
import { useAuth } from '../auth/AuthContext';
import { Badge, Button, Card, Empty, ErrorBox, ListItem, Loading, Screen, SearchBar } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { formatMoney, formatQty } from '../lib/format';

export default function ProductListScreen({ navigation, route }) {
  const { api } = useAuth();
  const belowMin = Boolean(route.params?.belowMin);
  const [text, setText] = useState(route.params?.q ?? '');
  const [q, setQ] = useState(route.params?.q ?? '');
  const list = useQuery(() => (belowMin ? api.get('/stock/below-minimum')
    : api.get('/products', { q, active: true, size: 50 }).then((r) => r.items)), [q, belowMin]);

  return (
    <Screen refreshing={list.refreshing} onRefresh={list.refresh}>
      {belowMin ? (
        <Button title="Tüm ürünleri göster" kind="secondary" onPress={() => navigation.setParams({ belowMin: undefined })} />
      ) : (
        <>
          <SearchBar value={text} onChangeText={setText} onSubmit={() => setQ(text)} placeholder="Kod, ad veya barkod ara" />
          <Button title="Barkod okut" kind="secondary" onPress={() => navigation.navigate('Scanner')} />
        </>
      )}
      <ErrorBox error={list.error} />
      {list.loading ? <Loading /> : (
        <Card title={belowMin ? 'Minimum stok altındakiler' : undefined}>
          {list.data?.length === 0 && <Empty text="Kayıt bulunamadı" />}
          {list.data?.map((p) => belowMin ? (
            <ListItem key={p.productId} title={p.productName} subtitle={`${p.productCode} · min ${formatQty(p.minStock)}`}
              right={<Badge text={`${formatQty(p.totalQuantity)} ${p.unitCode}`} tone="danger" />}
              onPress={() => navigation.navigate('ProductDetail', { id: p.productId, title: p.productCode })} />
          ) : (
            <ListItem key={p.id} title={p.name} subtitle={`${p.code}${p.barcode ? ` · ${p.barcode}` : ''}`}
              right={<Badge text={p.salesPrice !== null && p.salesPrice !== undefined ? formatMoney(p.salesPrice) : p.unitCode} />}
              onPress={() => navigation.navigate('ProductDetail', { id: p.id, title: p.code })} />
          ))}
        </Card>
      )}
    </Screen>
  );
}
