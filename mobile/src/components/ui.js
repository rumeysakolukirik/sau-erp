import { ActivityIndicator, Pressable, RefreshControl, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { colors } from '../theme';

export function Screen({ children, refreshing, onRefresh }) {
  return (
    <ScrollView style={s.screen} contentContainerStyle={s.content}
      refreshControl={onRefresh ? <RefreshControl refreshing={Boolean(refreshing)} onRefresh={onRefresh} /> : undefined}
      keyboardShouldPersistTaps="handled">
      {children}
    </ScrollView>
  );
}

export function Card({ title, children, right }) {
  return (
    <View style={s.card}>
      {(title || right) && (
        <View style={s.cardHead}>
          {title ? <Text style={s.cardTitle}>{title}</Text> : <View />}
          {right}
        </View>
      )}
      {children}
    </View>
  );
}

export function Row({ label, value, tone }) {
  return (
    <View style={s.row}>
      <Text style={s.rowLabel}>{label}</Text>
      <Text style={[s.rowValue, tone === 'danger' && { color: colors.danger, fontWeight: '600' }]}>{value ?? '—'}</Text>
    </View>
  );
}

export function Badge({ text, tone = 'info' }) {
  const t = { info: ['#e7eefb', colors.accent], success: [colors.successBg, colors.success],
    warn: [colors.warnBg, colors.warn], danger: [colors.dangerBg, colors.danger], muted: ['#eee', colors.muted] }[tone];
  return <Text style={[s.badge, { backgroundColor: t[0], color: t[1] }]}>{text}</Text>;
}

export function Button({ title, onPress, kind = 'primary', disabled }) {
  return (
    <Pressable onPress={onPress} disabled={disabled} accessibilityRole="button"
      style={({ pressed }) => [s.button, kind === 'primary' ? s.primary : kind === 'danger' ? s.danger : s.secondary,
        (pressed || disabled) && { opacity: 0.6 }]}>
      <Text style={[s.buttonText, kind === 'secondary' && { color: colors.accent }]}>{title}</Text>
    </Pressable>
  );
}

export function ListItem({ title, subtitle, right, onPress }) {
  return (
    <Pressable onPress={onPress} style={({ pressed }) => [s.item, pressed && { backgroundColor: '#f0f4fa' }]}>
      <View style={{ flex: 1 }}>
        <Text style={s.itemTitle} numberOfLines={1}>{title}</Text>
        {subtitle ? <Text style={s.itemSub} numberOfLines={1}>{subtitle}</Text> : null}
      </View>
      {right}
    </Pressable>
  );
}

export function SearchBar({ value, onChangeText, placeholder, onSubmit }) {
  return (
    <TextInput style={s.input} value={value} onChangeText={onChangeText} placeholder={placeholder}
      returnKeyType="search" onSubmitEditing={onSubmit} autoCapitalize="none" autoCorrect={false}
      placeholderTextColor={colors.muted} />
  );
}

export function Field({ label, children, error }) {
  return (
    <View style={{ marginBottom: 12 }}>
      <Text style={s.fieldLabel}>{label}</Text>
      {children}
      {error ? <Text style={s.fieldError}>{error}</Text> : null}
    </View>
  );
}

export const inputStyle = () => s.input;

export function Loading() {
  return <ActivityIndicator style={{ marginTop: 32 }} color={colors.accent} />;
}

/** API hatası: mesaj ve destek için "İz no". */
export function ErrorBox({ error }) {
  if (!error) return null;
  return (
    <View style={s.error}>
      <Text style={{ color: colors.danger }}>{error.message}</Text>
      {error.traceId ? <Text style={s.trace}>İz no: {error.traceId}</Text> : null}
    </View>
  );
}

export function Empty({ text }) {
  return <Text style={s.empty}>{text}</Text>;
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  content: { padding: 16, paddingBottom: 48 },
  card: { backgroundColor: colors.panel, borderRadius: 10, borderWidth: 1, borderColor: colors.border, padding: 14, marginBottom: 12 },
  cardHead: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 },
  cardTitle: { fontSize: 15, fontWeight: '700', color: colors.text },
  row: { flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 5, gap: 12 },
  rowLabel: { color: colors.muted, flexShrink: 0 },
  rowValue: { color: colors.text, flexShrink: 1, textAlign: 'right' },
  badge: { fontSize: 11, fontWeight: '700', paddingHorizontal: 8, paddingVertical: 2, borderRadius: 999, overflow: 'hidden' },
  button: { paddingVertical: 12, paddingHorizontal: 16, borderRadius: 8, alignItems: 'center', marginTop: 8 },
  primary: { backgroundColor: colors.accent },
  danger: { backgroundColor: colors.danger },
  secondary: { backgroundColor: colors.panel, borderWidth: 1, borderColor: colors.accent },
  buttonText: { color: '#fff', fontWeight: '700' },
  item: { flexDirection: 'row', alignItems: 'center', paddingVertical: 12, borderBottomWidth: 1, borderBottomColor: colors.border, gap: 8 },
  itemTitle: { fontSize: 15, fontWeight: '600', color: colors.text },
  itemSub: { fontSize: 13, color: colors.muted, marginTop: 2 },
  input: { backgroundColor: colors.panel, borderWidth: 1, borderColor: colors.border, borderRadius: 8, paddingHorizontal: 12, paddingVertical: 10, fontSize: 15, color: colors.text, marginBottom: 8 },
  fieldLabel: { color: colors.muted, marginBottom: 4, fontSize: 13 },
  fieldError: { color: colors.danger, fontSize: 12 },
  error: { backgroundColor: colors.dangerBg, padding: 12, borderRadius: 8, marginBottom: 12 },
  trace: { color: colors.muted, fontSize: 11, marginTop: 4 },
  empty: { color: colors.muted, textAlign: 'center', marginTop: 24 },
});
