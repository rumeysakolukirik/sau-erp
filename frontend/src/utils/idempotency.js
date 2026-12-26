/**
 * Kaydetme anahtarı (UUID v4). Form açılınca bir kez üretilir, her denemede aynısı gönderilir: bağlantı koptuğunda ilk
 * istek sunucuya ulaşmış olabilir, yeni anahtar ikinci bir kayıt açardı.
 */
export function newIdempotencyKey(source = globalThis.crypto) {
  if (source.randomUUID) return source.randomUUID();
  // randomUUID yalnızca https ve localhost'ta var; uygulama ağdaki IP adresinden http ile açılabilir
  const b = source.getRandomValues(new Uint8Array(16));
  b[6] = (b[6] & 0x0f) | 0x40;
  b[8] = (b[8] & 0x3f) | 0x80;
  const hex = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
  return hex.replace(/^(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-');
}
