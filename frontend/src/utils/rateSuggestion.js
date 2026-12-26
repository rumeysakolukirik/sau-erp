/**
 * Öneri gelince kur kutusunda ne yazacağı. Kullanıcının yazdığı veya kayıttan gelen kura dokunulmaz; yalnızca boş kutu
 * ve daha önce önerinin doldurduğu kutu güncellenir. Öneri yoksa eski öneri kutuda kalmaz.
 */
export function nextRate(current, lastSuggested, suggested) {
  const empty = current === '' || current == null;
  const ours = lastSuggested != null && Number(current) === Number(lastSuggested);
  if (!empty && !ours) return current;
  return suggested ?? '';
}
