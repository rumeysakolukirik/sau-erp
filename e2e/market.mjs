/**
 * Market zinciri örnek verisi: 1 merkez deposu, 2 bölge, 5 şube, bayi marketler. Tarihler çalıştırıldığı güne göredir;
 * böylece "son güne 9 gün kaldı" örneği her gün aynı sonucu verir. Kırtasiye örneğinden bağımsız çalışır.
 *
 *   node market.mjs        (uygulama açıkken, e2e klasöründe)
 *
 * Hikâye: merkez tedarikçiden yoğurt alır, şubelere dağıtır; Serdivan'da 75 koli elde kalacaktır, sistem 70 kolinin
 * Adapazarı'na gönderilmesini önerir (iş analizi 5.8). Kocaeli'deki süt transferi ise teslim edilmiş, 1 koli eksik çıkmıştır.
 */
import { pathToFileURL } from 'node:url';
import { API, daysAgo, iban, log, token } from './seed.mjs';

const REGIONS = [['SAKARYA', 'Sakarya Bölgesi'], ['KOCAELI', 'Kocaeli Bölgesi']];
const BRANCHES = [
  ['SB-01', 'Serdivan Şubesi', 'SAKARYA', 'Bahçelievler Mah. Çark Cad. No: 12, Serdivan / Sakarya'],
  ['SB-02', 'Adapazarı Şubesi', 'SAKARYA', 'Cumhuriyet Mah. Atatürk Bulv. No: 45, Adapazarı / Sakarya'],
  ['SB-03', 'Erenler Şubesi', 'SAKARYA', 'Yeni Mah. Sakarya Cad. No: 8, Erenler / Sakarya'],
  ['SB-04', 'İzmit Şubesi', 'KOCAELI', 'Kemalpaşa Mah. İstiklal Cad. No: 21, İzmit / Kocaeli'],
  ['SB-05', 'Gebze Şubesi', 'KOCAELI', 'Hacı Halil Mah. Zübeyde Hanım Cad. No: 3, Gebze / Kocaeli'],
];
// VKN'ler kontrol hanesi tutan uydurma numaralardır
const PARTIES = [
  ['T-101', 'SUPPLIER', 'Marmara Süt Ürünleri A.Ş.', 'Adapazarı', '540200101', 30, 0],
  ['B-101', 'CUSTOMER', 'Karasu Bayi Market Ltd. Şti.', 'Karasu', '540200102', 30, 250000],
  ['B-102', 'CUSTOMER', 'Hendek Bayi Market Ltd. Şti.', 'Hendek', '540200103', 15, 150000],
];
const PRODUCTS = [
  // kod, ad, barkod, alış, satış, tarih türü, asgari stok
  ['G-001', "Yoğurt 1 kg (6'lı koli)", '8690000001014', 150, 210, 'STT', 100],
  ['G-002', "Günlük Süt 1 L (12'li koli)", '8690000001021', 240, 318, 'STT', 50],
  ['G-003', "Beyaz Peynir 500 g (12'li koli)", '8690000001038', 900, 1180, 'STT', 20],
  ['G-004', "Kakaolu Bisküvi (24'lü koli)", '8690000001045', 180, 252, 'TETT', 40],
];
// Şubelerin 8 gün önceki açılış stoğu: şube, ürün, parti, son güne kalan gün, miktar
const OPENING = [
  ['SB-01', 'G-001', 'YG-0412', 9, 155],
  ['SB-02', 'G-001', 'YG-0412', 9, 90],
  ['SB-03', 'G-001', 'YG-0412', 9, 64],
  ['SB-04', 'G-002', 'ST-0418', 5, 145],
  ['SB-05', 'G-002', 'ST-0418', 5, 102],
  ['SB-01', 'G-004', 'BS-2210', 120, 40],
  ['SB-02', 'G-004', 'BS-2210', 120, 60],
  ['SB-04', 'G-004', 'BS-2210', 120, 50],
  ['MERKEZ', 'G-002', 'ST-0431', 12, 180],
  ['MERKEZ', 'G-004', 'BS-2210', 120, 400],
];
// Son 7 günün gün sonu satışı, en eskiden yeniye
const SALES = {
  'SB-01': { 'G-001': [4, 6, 5, 5, 6, 4, 5], 'G-004': [1, 2, 1, 1, 2, 1, 1] },
  'SB-02': { 'G-001': [9, 11, 10, 10, 12, 8, 10], 'G-004': [3, 2, 3, 4, 2, 3, 3] },
  'SB-03': { 'G-001': [4, 4, 3, 5, 4, 4, 4] },
  'SB-04': { 'G-002': [15, 14, 16, 15, 17, 13, 15], 'G-004': [2, 3, 2, 2, 3, 2, 2] },
  'SB-05': { 'G-002': [6, 6, 5, 7, 6, 6, 6] },
};

/** İlk 9 hanenin kontrol hanesini ekler. */
export function vkn(nine) {
  let sum = 0;
  for (let i = 0; i < 9; i++) {
    const t = (Number(nine[i]) + 9 - i) % 10;
    sum += t === 9 ? 9 : (t * 2 ** (9 - i)) % 9;
  }
  return nine + ((10 - (sum % 10)) % 10);
}

export async function seedMarket() {
  const tokens = {};
  for (const u of ['yonetici', 'muhasebe', 'satis', 'depo', 'sube', 'bolge']) tokens[u] = await token(u);
  const call = async (as, label, method, path, body) => {
    const form = body instanceof FormData;
    const res = await fetch(`${API}${path}`, {
      method,
      headers: { Authorization: `Bearer ${tokens[as]}`, Accept: 'application/json', ...(body && !form && { 'Content-Type': 'application/json' }) },
      body: form ? body : body && JSON.stringify(body),
    });
    const json = await res.json().catch(() => null);
    const ok = res.ok && json?.success !== false;
    log.push(`${ok ? '✅' : '⚠️'} Market: ${label}: HTTP ${res.status}${ok ? '' : ` ${json?.error?.message ?? ''} ${JSON.stringify(json?.error?.details ?? '')}`}`);
    return ok ? json.data : null;
  };

  if ((await call('yonetici', 'Bölgeler', 'GET', '/regions'))?.some((r) => r.code === 'SAKARYA')) {
    log.push('✅ Market: örnek veri zaten yüklü, ikinci kez yüklenmedi');
    return {};
  }

  // Tanımlar
  const region = {};
  for (const [code, name] of REGIONS) region[code] = (await call('yonetici', `Bölge ${name}`, 'POST', '/regions', { code, name }))?.id;
  const place = {};
  const known = await call('depo', 'Depolar', 'GET', '/warehouses');
  place.MERKEZ = known?.find((w) => w.code === 'MERKEZ')?.id
    ?? (await call('depo', 'Merkez deposu', 'POST', '/warehouses', { code: 'MERKEZ', name: 'Merkez Depo', address: 'Organize Sanayi 1. Yol No: 5, Arifiye / Sakarya' }))?.id;
  for (const [code, name, r, address] of BRANCHES) {
    place[code] = (await call('depo', name, 'POST', '/warehouses', { code, name, address, kind: 'BRANCH', regionId: region[r] }))?.id;
  }
  const me = async (u) => (await call(u, `Kullanıcı ${u}`, 'GET', '/me'))?.id;
  await call('yonetici', 'Bölge müdürü ataması', 'PUT', `/regions/users/${await me('bolge')}`, { regionId: region.SAKARYA });
  await call('yonetici', 'Şube çalışanı ataması', 'PUT', `/regions/users/${await me('sube')}`, { warehouseId: place['SB-01'] });

  const party = {};
  for (const [code, partyRole, title, taxOffice, nine, paymentTermDays, riskLimit] of PARTIES) {
    party[code] = await call('yonetici', title, 'POST', '/parties', {
      code, partyRole, legalType: 'CORPORATE', title, taxOffice, taxId: vkn(nine), currencyCode: 'TRY', paymentTermDays, riskLimit,
      email: `muhasebe@${code.toLowerCase()}.example`,
      addresses: [{ addressType: 'BILLING', title: 'Merkez', addressLine: 'Merkez Mah. Pazar Sok. No: 7', district: taxOffice, city: 'Sakarya', isDefault: true }],
    });
  }
  const unitId = (await call('depo', 'Birimler', 'GET', '/definitions/units'))?.find((u) => u.code === 'KOLI')?.id;
  const rates = await call('depo', 'KDV oranları', 'GET', '/definitions/vat-rates');
  const product = {};
  for (const [code, name, barcode, purchasePrice, salesPrice, expiryKind, minStock] of PRODUCTS) {
    product[code] = (await call('depo', name, 'POST', '/products', {
      code, name, barcode, productType: 'GOODS', unitId, vatRateId: rates?.find((r) => Number(r.rate) === 1)?.id,
      purchasePrice, salesPrice, currencyCode: 'TRY', trackStock: true, minStock, expiryKind,
    }))?.id;
  }

  // Şubelerin devir stoğu ve bir haftalık gün sonu satışı
  const cost = Object.fromEntries(PRODUCTS.map((p) => [p[0], p[3]]));
  const price = Object.fromEntries(PRODUCTS.map((p) => [p[0], p[4]]));
  for (const [where, code, lotNo, days, quantity] of OPENING) {
    await call('depo', `Devir ${where} ${lotNo}`, 'POST', '/stock/movements', {
      productId: product[code], warehouseId: place[where], movementType: 'OPENING', movementDate: daysAgo(8), quantity,
      unitCost: cost[code], description: 'Devir stoğu', lotNo, expiryDate: daysAgo(-days),
    });
  }
  // Son gün ayrı dosyadır: şubelerin her akşam gönderdiği dosya budur
  for (const [name, from, to] of [['gun-sonu-devir.csv', 0, 6], [`gun-sonu-${daysAgo(1)}.csv`, 6, 7]]) {
    const rows = ['sube_kodu;tarih;urun_kodu;miktar;tutar'];
    for (let i = from; i < to; i++) {
      for (const [branch, items] of Object.entries(SALES)) {
        for (const [code, quantities] of Object.entries(items)) {
          rows.push([branch, daysAgo(7 - i), code, quantities[i], `${quantities[i] * price[code]},00`].join(';'));
        }
      }
    }
    const form = new FormData();
    form.append('file', new Blob([`${rows.join('\n')}\n`], { type: 'text/csv' }), name);
    await call('depo', `Gün sonu ${name}`, 'POST', '/branch-sales', form);
  }

  // Fatura kabul: yoğurt faturası onaylanıp partisiyle stoğa girer, peynir faturası yönetici onayında bekler
  const incoming = (invoiceNo, ago, code, quantity) => call('muhasebe', `Gelen fatura ${invoiceNo}`, 'POST', '/inbox', {
    source: 'PAPER', senderTaxId: vkn(PARTIES[0][4]), senderTitle: PARTIES[0][2], invoiceNo, issueDate: daysAgo(ago), dueDate: daysAgo(ago - 30),
    lines: [{ description: PRODUCTS.find((p) => p[0] === code)[1], sellerItemCode: code, quantity, unitPrice: cost[code], vatRate: 1, unitCode: 'CT' }],
  });
  const yogurt = await incoming('MRS2026000004127', 1, 'G-001', 300);
  if (yogurt) {
    const accepted = await call('muhasebe', 'Yoğurt faturası kabul', 'POST', `/inbox/${yogurt.id}/accept`);
    await call('muhasebe', 'Yoğurt faturası aktarım', 'POST', `/inbox/${yogurt.id}/register`, {
      warehouseId: place.MERKEZ, receiveStock: true, lots: [{ lineId: (accepted ?? yogurt).lines[0].id, lotNo: 'YG-0419', expiryDate: daysAgo(-21) }],
    });
  }
  const cheese = await incoming('MRS2026000004139', 0, 'G-003', 80);
  if (cheese) await call('muhasebe', 'Peynir faturası onaya', 'POST', `/inbox/${cheese.id}/accept`);

  // Fatura kesme, cari ve tahsilat: bayi markete satış
  const sell = async (code, ago, lines) => {
    const inv = await call('satis', `Bayi faturası ${code}`, 'POST', '/invoices', {
      partyId: party[code]?.id, issueDate: daysAgo(ago), dueDate: daysAgo(ago - 30), warehouseId: place.MERKEZ,
      lines: lines.map(([c, quantity]) => ({ productId: product[c], quantity })),
    });
    if (!inv) return null;
    await call('muhasebe', `Bayi faturası onayı ${code}`, 'POST', `/invoices/${inv.id}/approve`);
    await call('muhasebe', `Bayi faturası gönderimi ${code}`, 'POST', `/invoices/${inv.id}/send`);
    return inv;
  };
  // Aynı güne yazılır: serideki son faturadan önceki tarihe fatura kesilemez (BR-04)
  const invoice = await sell('B-101', 0, [['G-001', 60], ['G-002', 30], ['G-004', 25]]);
  await sell('B-101', 0, [['G-004', 40]]);
  await sell('B-102', 0, [['G-001', 45], ['G-002', 20]]);
  let kasa = (await call('muhasebe', 'Hesaplar', 'GET', '/treasury-accounts'))?.find?.((a) => a.code === 'BANKA-01');
  kasa ??= await call('muhasebe', 'Banka hesabı', 'POST', '/treasury-accounts',
    { code: 'BANKA-01', name: 'Ziraat Bankası Vadesiz', accountType: 'BANK', bankName: 'Ziraat Bankası', iban: iban(1) });
  await call('muhasebe', 'Bayi tahsilatı', 'POST', '/payments', {
    direction: 'COLLECTION', method: 'BANK_TRANSFER', partyId: party['B-101']?.id, accountId: kasa?.id, paymentDate: daysAgo(0), amount: 15000,
    description: 'Havale ile tahsilat', autoAllocate: true,
  });

  // Merkezden şubeye dağıtım yolda; Kocaeli'deki süt önerisi onaylanır, sevk edilir ve 1 koli eksik teslim alınır
  const sent = await call('depo', 'Gebze dağıtımı', 'POST', '/transfers', {
    fromWarehouseId: place.MERKEZ, toWarehouseId: place['SB-05'], note: 'Haftalık dağıtım', lines: [{ productId: product['G-001'], quantity: 40 }],
  });
  if (sent) await call('depo', 'Gebze sevki', 'POST', `/transfers/${sent.id}/ship`, { vehiclePlate: '54 ABC 101' });
  const proposals = await call('yonetici', 'Öneriler', 'GET', '/transfers?status=PROPOSED');
  const milk = proposals?.find((t) => t.from.code === 'SB-05');
  if (milk) {
    await call('yonetici', 'Süt transferi onayı', 'POST', `/transfers/${milk.id}/approve`);
    await call('depo', 'Süt transferi sevki', 'POST', `/transfers/${milk.id}/ship`, { vehiclePlate: '41 KC 220' });
    // Gönderen teslim alamaz: teslimi İzmit'e geçici atanan şube çalışanı yapar
    await call('yonetici', 'Şube çalışanı İzmit', 'PUT', `/regions/users/${await me('sube')}`, { warehouseId: place['SB-04'] });
    await call('sube', 'Süt transferi teslimi', 'POST', `/transfers/${milk.id}/receive`,
      { lines: milk.lines.map((l) => ({ lineId: l.id, quantity: l.quantity - 1 })) });
    await call('yonetici', 'Şube çalışanı Serdivan', 'PUT', `/regions/users/${await me('sube')}`, { warehouseId: place['SB-01'] });
  }
  await call('yonetici', 'Radar taraması', 'POST', '/radar/scan');
  return { proposal: proposals?.find((t) => t.from.code === 'SB-01'), milk, sent, invoice, cheese, dealer: party['B-101'], yogurt: product['G-001'] };
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  await seedMarket();
  console.log(log.join('\n'));
}
