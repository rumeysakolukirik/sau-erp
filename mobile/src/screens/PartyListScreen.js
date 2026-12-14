import { useState } from 'react';
import { useAuth } from '../auth/AuthContext';
import { Badge, Card, Empty, ErrorBox, ListItem, Loading, Screen, SearchBar } from '../components/ui';
import { useQuery } from '../components/useQuery';

export default function PartyListScreen({ navigation }) {
  const { api } = useAuth();
  const [text, setText] = useState('');
  const [q, setQ] = useState('');
  const list = useQuery(() => api.get('/parties', { q, active: true, size: 50 }), [q]);
  return (
    <Screen refreshing={list.refreshing} onRefresh={list.refresh}>
      <SearchBar value={text} onChangeText={setText} onSubmit={() => setQ(text)} placeholder="Kod, unvan veya VKN/TCKN ara" />
      <ErrorBox error={list.error} />
      {list.loading ? <Loading /> : (
        <Card>
          {list.data?.items.length === 0 && <Empty text="Kayıt bulunamadı" />}
          {list.data?.items.map((p) => (
            <ListItem key={p.id} title={p.displayName} subtitle={`${p.code} · ${p.taxId}`}
              right={<Badge text={p.partyRole === 'SUPPLIER' ? 'Tedarikçi' : p.partyRole === 'BOTH' ? 'Müş.+Ted.' : 'Müşteri'} />}
              onPress={() => navigation.navigate('PartyDetail', { id: p.id, title: p.code })} />
          ))}
        </Card>
      )}
    </Screen>
  );
}
