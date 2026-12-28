import * as Crypto from 'expo-crypto';
import { useState } from 'react';
import { Alert, Pressable, Text, TextInput, View } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { Button, Card, ErrorBox, Field, Screen, inputStyle } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { formatMoney, localIsoDate } from '../lib/format';
import { parseMoney } from '../lib/money';
import { colors } from '../theme';

/** Sahada tahsilat: nakit veya havale; en eski vadeli faturalara otomatik kapanır (FIN-04). */
export default function CollectionScreen({ route, navigation }) {
  const { api } = useAuth();
  const { partyId, partyName } = route.params;
  const accounts = useQuery(() => api.get('/treasury-accounts'), []);
  const [method, setMethod] = useState('CASH');
  const [accountId, setAccountId] = useState(null);
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [error, setError] = useState(null);
  const [saving, setSaving] = useState(false);
  // Ekran açılınca bir kez üretilir: bağlantı koparsa ikinci deneme aynı anahtarla gider, çift tahsilat oluşmaz
  const [idempotencyKey] = useState(() => Crypto.randomUUID());

  const choices = (accounts.data ?? []).filter((a) => a.active && a.currencyCode === 'TRY'
    && (method === 'CASH' ? a.accountType === 'CASH' : a.accountType === 'BANK'));

  const value = parseMoney(amount);

  const save = async () => {
    setError(null);
    setSaving(true);
    try {
      const p = await api.post('/payments', {
        direction: 'COLLECTION', method, partyId, accountId, paymentDate: localIsoDate(),
        amount: value, currencyCode: 'TRY',
        description: description || null, autoAllocate: true,
      }, { idempotencyKey });
      Alert.alert('Tahsilat kaydedildi', `${p.paymentNo}\nKapanan: ${formatMoney(p.allocatedAmount)} TL`);
      navigation.goBack();
    } catch (e) {
      setError(e);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Screen>
      <Card title={partyName}>
        <ErrorBox error={error} />
        <Field label="Yöntem">
          <View style={{ flexDirection: 'row', gap: 8 }}>
            {[['CASH', 'Nakit'], ['BANK_TRANSFER', 'Havale/EFT']].map(([k, l]) => (
              <Pressable key={k} onPress={() => { setMethod(k); setAccountId(null); }}
                style={{ flex: 1, padding: 10, borderRadius: 8, borderWidth: 1, alignItems: 'center',
                  borderColor: method === k ? colors.accent : colors.border, backgroundColor: method === k ? '#e7eefb' : '#fff' }}>
                <Text style={{ color: method === k ? colors.accent : colors.text, fontWeight: '600' }}>{l}</Text>
              </Pressable>
            ))}
          </View>
        </Field>
        <Field label={method === 'CASH' ? 'Kasa' : 'Banka hesabı'}>
          {choices.map((a) => (
            <Pressable key={a.id} onPress={() => setAccountId(a.id)}
              style={{ padding: 10, borderRadius: 8, borderWidth: 1, marginBottom: 6,
                borderColor: accountId === a.id ? colors.accent : colors.border }}>
              <Text>{a.code} · {a.name}</Text>
            </Pressable>
          ))}
          {choices.length === 0 && <Text style={{ color: colors.muted }}>Uygun hesap yok</Text>}
        </Field>
        <Field label="Tutar (TL)" error={amount && value === null ? 'Tutarı 1.250,50 biçiminde yazın' : null}>
          <TextInput style={inputStyle()} keyboardType="decimal-pad" value={amount} onChangeText={setAmount} placeholder="0,00" />
        </Field>
        <Field label="Açıklama">
          <TextInput style={inputStyle()} value={description} onChangeText={setDescription} />
        </Field>
        <Text style={{ color: colors.muted, fontSize: 12 }}>Tutar en eski vadeli açık faturalara otomatik kapatılır.</Text>
        <Button title={saving ? 'Kaydediliyor…' : value === null ? 'Tahsilatı kaydet' : `${formatMoney(value)} TL tahsilatı kaydet`} onPress={save}
          disabled={saving || !accountId || value === null} />
      </Card>
    </Screen>
  );
}
