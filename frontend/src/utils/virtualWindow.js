/**
 * Liste sanallaştırma (virtualization) hesabı: yalnızca görünen satırlar (± tampon) çizilir,
 * üstte ve altta boş satırlar toplam yüksekliği korur. Satır yüksekliği sabittir.
 *
 * @returns {{start:number, end:number, padTop:number, padBottom:number}} end hariç
 */
export function computeWindow({ count, rowHeight, scrollTop, viewportHeight, overscan = 8 }) {
  if (count <= 0) return { start: 0, end: 0, padTop: 0, padBottom: 0 };
  const first = Math.floor(Math.max(0, scrollTop) / rowHeight);
  const visible = Math.ceil(viewportHeight / rowHeight);
  const start = Math.max(0, Math.min(count - 1, first - overscan));
  const end = Math.min(count, first + visible + overscan);
  return { start, end, padTop: start * rowHeight, padBottom: (count - end) * rowHeight };
}
