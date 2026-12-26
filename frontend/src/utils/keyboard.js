// Klavyeyle gezinmenin saf mantığı (bileşenlerden bağımsız test edilir).

/** Liste açılınca işaretlenecek satır: arama yazılmadıysa hiçbiri, böylece boş kutuda Enter yanlışlıkla seçmez. */
export const firstActive = (text, count) => (text.trim() && count > 0 ? 0 : -1);

/** Ok tuşu: sondan başa, baştan sona döner. */
export function moveActive(active, step, count) {
  if (count === 0) return -1;
  if (active < 0) return step > 0 ? 0 : count - 1;
  return (active + step + count) % count;
}

/** Kalemde Enter'dan sonra nereye gidilir? Miktarsız kalemde kalınır, son kalemden sonra yeni kalem açılır. */
export function afterLineEnter(lines, index) {
  if (!(Number(lines[index].quantity) > 0)) return { line: index, field: 'quantity' };
  const next = index + 1;
  if (next === lines.length) return { line: next, field: 'product', add: true };
  return { line: next, field: lines[next].product ? 'quantity' : 'product' };
}

/** Enter ile açılıp boş bırakılan son kalem kayda gönderilmez; tek kalem varsa kalır ki sunucu eksik alanı söylesin. */
export function withoutBlankTail(lines) {
  const last = lines[lines.length - 1];
  const blank = lines.length > 1 && !last.product && !last.description?.trim() && !last.despatchLineId;
  return blank ? lines.slice(0, -1) : lines;
}
