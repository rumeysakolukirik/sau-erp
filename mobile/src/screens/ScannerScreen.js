import { CameraView, useCameraPermissions } from 'expo-camera';
import { useRef, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { Button, ErrorBox } from '../components/ui';
import { colors } from '../theme';

/**
 * Barkod okutma: EAN-13/8, Code-128 ve QR. Okunan kod ürün kodu veya barkodla aranır; tek sonuç varsa
 * doğrudan ürün detayı, birden fazlaysa arama listesi açılır.
 */
export default function ScannerScreen({ navigation }) {
  const { api } = useAuth();
  const [permission, requestPermission] = useCameraPermissions();
  const [error, setError] = useState(null);
  const busy = useRef(false);

  if (!permission) return <View style={s.center} />;
  if (!permission.granted) {
    return (
      <View style={s.center}>
        <Text style={s.text}>Barkod okutmak için kamera izni gerekiyor.</Text>
        <Button title="İzin ver" onPress={requestPermission} />
      </View>
    );
  }

  const onScanned = async ({ data }) => {
    if (busy.current) return;
    busy.current = true;
    try {
      const r = await api.get('/products', { q: data, active: true, size: 5 });
      if (r.items.length === 1) {
        navigation.replace('ProductDetail', { id: r.items[0].id, title: r.items[0].code });
      } else {
        navigation.replace('ProductList', { q: data });
      }
    } catch (e) {
      setError(e);
      busy.current = false;
    }
  };

  return (
    <View style={{ flex: 1, backgroundColor: '#000' }}>
      <CameraView style={{ flex: 1 }} facing="back" onBarcodeScanned={onScanned}
        barcodeScannerSettings={{ barcodeTypes: ['ean13', 'ean8', 'code128', 'qr'] }} />
      <View style={s.overlay}>
        <ErrorBox error={error} />
        <Text style={{ color: '#fff', textAlign: 'center' }}>Barkodu çerçeveye hizalayın</Text>
      </View>
    </View>
  );
}

const s = StyleSheet.create({
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 24, backgroundColor: colors.bg },
  text: { color: colors.text, textAlign: 'center', marginBottom: 12 },
  overlay: { position: 'absolute', bottom: 40, left: 16, right: 16 },
});
