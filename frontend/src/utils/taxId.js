// VKN / TCKN kontrol hanesi doğrulaması (backend'deki TaxIdValidator ile aynı kurallar).

export function isValidVkn(vkn) {
  if (!/^\d{10}$/.test(vkn ?? '')) return false;
  let sum = 0;
  for (let i = 0; i < 9; i++) {
    const tmp = (Number(vkn[i]) + 9 - i) % 10;
    let value = (tmp * 2 ** (9 - i)) % 9;
    if (tmp !== 0 && value === 0) value = 9;
    sum += value;
  }
  return (10 - (sum % 10)) % 10 === Number(vkn[9]);
}

export function isValidTckn(tckn) {
  if (!/^[1-9]\d{10}$/.test(tckn ?? '')) return false;
  if (tckn === '11111111111') return true; // nihai tüketici
  const d = [...tckn].map(Number);
  const odd = d[0] + d[2] + d[4] + d[6] + d[8];
  const even = d[1] + d[3] + d[5] + d[7];
  const d10 = (((odd * 7 - even) % 10) + 10) % 10;
  return d10 === d[9] && (odd + even + d[9]) % 10 === d[10];
}

/** Hata mesajı ya da null. */
export function taxIdError(legalType, taxId) {
  const value = (taxId ?? '').replace(/\s/g, '');
  if (!value) return 'VKN/TCKN zorunludur';
  if (legalType === 'CORPORATE') return isValidVkn(value) ? null : 'Geçerli bir VKN giriniz (10 hane)';
  return isValidTckn(value) ? null : 'Geçerli bir TCKN giriniz (11 hane)';
}
