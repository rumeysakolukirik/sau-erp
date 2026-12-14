import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { Text } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { can } from '../lib/roles';
import CollectionScreen from '../screens/CollectionScreen';
import HomeScreen from '../screens/HomeScreen';
import InboxDetailScreen from '../screens/InboxDetailScreen';
import InboxListScreen from '../screens/InboxListScreen';
import InvoiceDetailScreen from '../screens/InvoiceDetailScreen';
import InvoiceListScreen from '../screens/InvoiceListScreen';
import LoginScreen from '../screens/LoginScreen';
import PartyDetailScreen from '../screens/PartyDetailScreen';
import PartyListScreen from '../screens/PartyListScreen';
import ProductDetailScreen from '../screens/ProductDetailScreen';
import ProductListScreen from '../screens/ProductListScreen';
import ScannerScreen from '../screens/ScannerScreen';
import { colors } from '../theme';

const Tab = createBottomTabNavigator();
const header = { headerStyle: { backgroundColor: colors.navy }, headerTintColor: '#fff' };
const titleFromRoute = ({ route }) => ({ title: route.params?.title ?? '' });

function stack(screens) {
  const Stack = createNativeStackNavigator();
  return function TabStack() {
    return (
      <Stack.Navigator screenOptions={header}>
        {screens.map(([name, component, options]) => <Stack.Screen key={name} name={name} component={component} options={options} />)}
      </Stack.Navigator>
    );
  };
}

const HomeStack = stack([['Home', HomeScreen, { title: 'SAÜ ERP' }]]);
const PartyStack = stack([
  ['PartyList', PartyListScreen, { title: 'Cari Hesaplar' }],
  ['PartyDetail', PartyDetailScreen, titleFromRoute],
  ['Collection', CollectionScreen, { title: 'Tahsilat' }],
]);
const StockStack = stack([
  ['ProductList', ProductListScreen, { title: 'Ürünler ve Stok' }],
  ['ProductDetail', ProductDetailScreen, titleFromRoute],
  ['Scanner', ScannerScreen, { title: 'Barkod okut' }],
]);
const InvoiceStack = stack([
  ['InvoiceList', InvoiceListScreen, { title: 'Satış Faturaları' }],
  ['InvoiceDetail', InvoiceDetailScreen, titleFromRoute],
]);
const InboxStack = stack([
  ['InboxList', InboxListScreen, { title: 'Gelen Faturalar' }],
  ['InboxDetail', InboxDetailScreen, titleFromRoute],
]);

const icon = (glyph) => ({ color }) => <Text style={{ color, fontSize: 18 }}>{glyph}</Text>;

/** Rol bazlı sekmeler: ekranlar web ile aynı yetki kurallarına uyar (asıl kontrol backend'de). */
export default function RootNavigator() {
  const { status, user } = useAuth();
  if (status !== 'signedIn') return <LoginScreen />;
  return (
    <Tab.Navigator screenOptions={{ headerShown: false, tabBarActiveTintColor: colors.accent }}>
      <Tab.Screen name="HomeTab" component={HomeStack} options={{ title: 'Ana Sayfa', tabBarIcon: icon('⌂') }} />
      <Tab.Screen name="PartyTab" component={PartyStack} options={{ title: 'Cari', tabBarIcon: icon('☺') }} />
      <Tab.Screen name="StockTab" component={StockStack} options={{ title: 'Stok', tabBarIcon: icon('▦') }} />
      {can.seeInvoices(user) && (
        <Tab.Screen name="InvoiceTab" component={InvoiceStack} options={{ title: 'Faturalar', tabBarIcon: icon('≡') }} />
      )}
      {can.seeInbox(user) && (
        <Tab.Screen name="InboxTab" component={InboxStack} options={{ title: 'Onaylar', tabBarIcon: icon('✓') }} />
      )}
    </Tab.Navigator>
  );
}
