import { StyleSheet, Text, View } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { Button, ErrorBox } from '../components/ui';
import { config } from '../config';
import { colors } from '../theme';

export default function LoginScreen() {
  const { signIn, connect, ready, error, discoveryError } = useAuth();
  return (
    <View style={s.wrap}>
      <Text style={s.brand}>SAÜ ERP</Text>
      <Text style={s.sub}>Fatura · Cari · Stok · Finans</Text>
      <ErrorBox error={error} />
      {discoveryError && (
        <Text style={s.hint}>Kimlik sunucusuna ulaşılamıyor: {config.keycloakUrl}{'\n'}Telefon ve bilgisayar aynı ağda mı, adres doğru mu?</Text>
      )}
      <View style={{ width: '100%' }}>
        {discoveryError
          ? <Button title="Yeniden dene" onPress={connect} />
          : <Button title={ready ? 'Giriş yap' : 'Bağlanıyor…'} onPress={signIn} disabled={!ready} />}
      </View>
      <Text style={s.hint}>Giriş ve iki adımlı doğrulama güvenli tarayıcıda yapılır; şifreniz uygulamaya girmez.</Text>
    </View>
  );
}

const s = StyleSheet.create({
  wrap: { flex: 1, backgroundColor: colors.navy, alignItems: 'center', justifyContent: 'center', padding: 24, gap: 12 },
  brand: { fontSize: 32, fontWeight: '800', color: '#fff' },
  sub: { color: '#cfd6e4', marginBottom: 24 },
  hint: { color: '#cfd6e4', fontSize: 12, textAlign: 'center', marginTop: 12 },
});
