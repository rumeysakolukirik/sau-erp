import { useState } from 'react';
import { Alert, Text, TextInput, View } from 'react-native';
import { useAuth } from '../auth/AuthContext';
import { Badge, Button, Card, ErrorBox, Loading, Row, Screen, inputStyle } from '../components/ui';
import { useQuery } from '../components/useQuery';
import { CHECK_NAMES, formatDate, formatMoney, INBOX_STATUSES } from '../lib/format';
import { can } from '../lib/roles';
import { colors } from '../theme';

const OBJECTION_METHODS = { KEP: 'KEP', NOTER: 'Noter', TAAHHUTLU_MEKTUP: 'Taahhütlü mektup' };

function localToday() {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, '0')}-${String(n.getDate()).padStart(2, '0')}`;
}

const ICON = { PASS: '✓', WARN: '!', FAIL: '✗' };
const ICON_COLOR = { PASS: colors.success, WARN: colors.warn, FAIL: colors.danger };

/** Gelen fatura: kontroller, kabul / ret ve yönetici onayı — telefondan karar. */
export default function InboxDetailScreen({ route }) {
  const { api, user } = useAuth();
  const doc = useQuery(() => api.get(`/inbox/${route.params.id}`), [route.params.id]);
  const [reason, setReason] = useState('');
  const [objection, setObjection] = useState({ method: null, reference: '' });
  const [rejecting, setRejecting] = useState(false);
  const [error, setError] = useState(null);
  const d = doc.data;

  const act = async (path, body, successText) => {
    setError(null);
    try {
      await api.post(`/inbox/${route.params.id}/${path}`, body);
      setRejecting(false);
      doc.refresh();
      Alert.alert(successText);
    } catch (e) {
      setError(e);
    }
  };

  const confirmAccept = () => {
    const text = d.approvalRequired && d.status !== 'PENDING_APPROVAL' && !user.roles.includes('YONETICI')
      ? `Tutar onay limitini (${formatMoney(d.approvalLimit)} TL) aşıyor; belge yönetici onayına gidecek.`
      : d.profile === 'TICARIFATURA' ? 'Faturaya KABUL yanıtı gönderilecek.' : 'Fatura kabul edilecek.';
    Alert.alert('Kabul', text, [
      { text: 'Vazgeç', style: 'cancel' },
      { text: 'Onayla', onPress: () => act('accept', undefined, 'İşlem tamamlandı') },
    ]);
  };

  if (doc.loading) return <Loading />;
  const basic = d && d.source === 'E_INVOICE' && d.profile === 'TEMELFATURA';
  const waiting = d?.steps?.find((s) => !s.completedAt);
  const open = d && ['NEW', 'IN_REVIEW', 'PENDING_APPROVAL'].includes(d.status);
  return (
    <Screen refreshing={doc.refreshing} onRefresh={doc.refresh}>
      <ErrorBox error={doc.error || error} />
      {d && (
        <>
          <Card title={d.invoiceNo} right={<Badge text={INBOX_STATUSES[d.status]} tone={d.status === 'PENDING_APPROVAL' ? 'warn' : 'info'} />}>
            <Row label="Gönderen" value={d.senderTitle ?? d.senderTaxId} />
            {waiting ? <Row label="Bekleyen adım" value={waiting.name} /> : null}
            <Row label="Eşleşen cari" value={d.partyCode ? `${d.partyCode} · ${d.partyName}` : 'Eşleşmedi'} tone={d.partyCode ? undefined : 'danger'} />
            <Row label="Tarih" value={formatDate(d.issueDate)} />
            <Row label="Tutar" value={formatMoney(d.payableAmount, d.currencyCode)} />
            {d.responseDeadline ? <Row label="Yanıt süresi" value={`${formatDate(d.responseDeadline)}${d.daysLeft !== null && d.daysLeft !== undefined ? ` (${d.daysLeft} gün)` : ''}`}
              tone={d.daysLeft !== null && d.daysLeft <= 2 ? 'danger' : undefined} /> : null}
            {d.approvalRequired ? <Row label="Onay limiti" value={`${formatMoney(d.approvalLimit)} TL aşıldı`} tone="danger" /> : null}
            {d.objectionMethod ? <Row label="İtiraz" value={`${OBJECTION_METHODS[d.objectionMethod]} · ${d.objectionReference}`} /> : null}
            {d.rejectReason ? <Row label="Ret gerekçesi" value={d.rejectReason} /> : null}
          </Card>
          <Card title="Kontroller">
            {d.checks.map((c) => (
              <View key={c.code} style={{ flexDirection: 'row', gap: 8, marginBottom: 8 }}>
                <Text style={{ color: ICON_COLOR[c.result], fontWeight: '800', width: 16 }}>{ICON[c.result]}</Text>
                <View style={{ flex: 1 }}>
                  <Text style={{ fontWeight: '600', color: colors.text }}>{CHECK_NAMES[c.code]}</Text>
                  <Text style={{ color: colors.muted, fontSize: 13 }}>{c.message}</Text>
                </View>
              </View>
            ))}
          </Card>
          <Card title="Kalemler">
            {d.lines.map((l) => <Row key={l.id} label={l.description} value={formatMoney(l.lineAmount)} />)}
          </Card>
          {open && can.decideInbox(user, d) && (
            <Card title="Karar">
              {!rejecting ? (
                <>
                  <Button title={d.status === 'PENDING_APPROVAL' ? 'Yönetici olarak onayla' : 'Kabul et'} onPress={confirmAccept} />
                  <Button title="Reddet" kind="secondary" onPress={() => setRejecting(true)} />
                </>
              ) : (
                <>
                  <TextInput style={inputStyle()} placeholder="Ret gerekçesi (zorunlu)" value={reason} onChangeText={setReason} multiline />
                  {basic && (
                    <>
                      <Text style={{ color: colors.warn, marginBottom: 8 }}>
                        Temel e-Fatura sistemden reddedilemez. Bugün KEP, noter veya taahhütlü mektupla yaptığınız itirazın bilgisini girin.
                      </Text>
                      {Object.entries(OBJECTION_METHODS).map(([k, label]) => (
                        <Button key={k} title={objection.method === k ? `✓ ${label}` : label} kind="secondary"
                          onPress={() => setObjection({ ...objection, method: k })} />
                      ))}
                      <TextInput style={inputStyle()} placeholder="Belge / gönderi no" value={objection.reference}
                        onChangeText={(reference) => setObjection({ ...objection, reference })} />
                    </>
                  )}
                  <Button title="Reddi gönder" kind="danger"
                    disabled={!reason.trim() || (basic && (!objection.method || !objection.reference.trim()))}
                    onPress={() => act('reject', basic
                      ? { reason, objectionMethod: objection.method, objectionReference: objection.reference, objectionDate: localToday() }
                      : { reason }, 'Fatura reddedildi')} />
                  <Button title="Vazgeç" kind="secondary" onPress={() => setRejecting(false)} />
                </>
              )}
            </Card>
          )}
        </>
      )}
    </Screen>
  );
}
