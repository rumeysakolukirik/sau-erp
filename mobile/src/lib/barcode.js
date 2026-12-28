/** Arama "içinde geçen" kayıtları da getirir; okutulan kod yalnızca kodu veya barkodu birebir aynı olan üründür. */
export function exactProduct(items, scanned) {
  const code = String(scanned).trim();
  return items.find((p) => p.barcode === code || p.code === code) ?? null;
}
