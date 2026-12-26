/**
 * Mutabakat satırı: veritabanı toplamı yalnızca kayıt yazıldıysa vardır. API boş alanı hiç göndermediği için
 * denemede ve hatalı pakette targetControlTotal null değil undefined gelir.
 */
export function reconciliation(batch) {
  const written = batch.targetControlTotal !== undefined && batch.targetControlTotal !== null;
  return { written, matched: written && Number(batch.targetControlTotal) === Number(batch.sourceControlTotal) };
}
