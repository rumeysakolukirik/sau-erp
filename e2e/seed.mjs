/**
 * Demo verisini API üzerinden yükler (ekran görüntüleri dolu görünsün):
 * depo, kasa/banka, demo-data CSV'leri (veri geçişi), satış faturaları, gelen fatura, tahsilat.
 * Her adım "en iyi çaba" ile yapılır; hata olursa raporlanır ama tur devam eder.
 */
import { readFileSync } from 'node:fs';

export const API = process.env.API_URL ?? 'http://localhost:8080/api/v1';
const KC = process.env.KEYCLOAK_URL ?? 'http://localhost:8180';
export const log = [];

export async function token(username, password = 'Sifre123!') {
  const res = await fetch(`${KC}/realms/erp/protocol/openid-connect/token`, {
    method: 'POST',
    body: new URLSearchParams({ grant_type: 'password', client_id: 'erp-ci', client_secret: 'erp-ci-secret', username, password }),
  });
  if (!res.ok) throw new Error(`token ${username}: ${res.status} ${await res.text()}`);
  return (await res.json()).access_token;
}

export function iban(seed) {
  const bban = `000620${String(9_200_000_000_000_000n + BigInt(seed)).padStart(16, '0')}`;
  const check = 98n - (BigInt(`${bban}292700`) % 97n);
  return `TR${String(check).padStart(2, '0')}${bban}`;
}

const iso = (d) => d.toISOString().slice(0, 10);
export const daysAgo = (n) => { const d = new Date(); d.setDate(d.getDate() - n); return iso(d); };

export async function seed() {
  // Rol ayrımı: yönetici veri geçişi yapar ve onaylar; muhasebe kasa/banka, tahsilat, gelen fatura girer;
  // satış faturayı taslak olarak hazırlar (bkz. İş Analiz rol matrisi).
  const tokens = { yonetici: await token('yonetici'), muhasebe: await token('muhasebe'), satis: await token('satis'), depo: await token('depo') };
  let as = 'yonetici';
  const call = async (label, method, path, body, { form } = {}) => {
    const headers = { Authorization: `Bearer ${tokens[as]}`, Accept: 'application/json' };
    let payload;
    if (form) payload = form;
    else if (body !== undefined) { headers['Content-Type'] = 'application/json'; payload = JSON.stringify(body); }
    const res = await fetch(`${API}${path}`, { method, headers, body: payload });
    const json = await res.json().catch(() => null);
    const ok = res.ok && json?.success !== false;
    log.push(`${ok ? '✅' : '⚠️'} ${label}: HTTP ${res.status}${ok ? '' : ` — ${json?.error?.message ?? ''} ${JSON.stringify(json?.error?.details ?? '')}`}`);
    return ok ? json?.data : null;
  };
  const upload = (label, entity, file) => {
    const form = new FormData();
    form.append('file', new Blob([readFileSync(new URL(`../demo-data/${file}`, import.meta.url))], { type: 'text/csv' }), file);
    return call(label, 'POST', `/migration/${entity}?dryRun=false`, undefined, { form });
  };

  await call('Depo MERKEZ', 'POST', '/warehouses', { code: 'MERKEZ', name: 'Merkez Depo' });
  as = 'muhasebe';
  await call('Kasa KASA-01', 'POST', '/treasury-accounts', { code: 'KASA-01', name: 'Merkez Kasa', accountType: 'CASH' });
  await call('Banka BANKA-01', 'POST', '/treasury-accounts', { code: 'BANKA-01', name: 'Ziraat Bankası Vadesiz', accountType: 'BANK', bankName: 'Ziraat Bankası', iban: iban(1) });
  as = 'yonetici';
  await upload('Veri geçişi: cari kartlar', 'PARTY', '01-cari-kartlar.csv');
  await upload('Veri geçişi: ürün kartları', 'PRODUCT', '02-urun-kartlari.csv');
  await upload('Veri geçişi: cari açılış', 'PARTY_OPENING', '03-cari-acilis-bakiyeleri.csv');
  await upload('Veri geçişi: stok açılış', 'STOCK_OPENING', '04-stok-acilis.csv');
  await upload('Veri geçişi: kasa/banka açılış', 'TREASURY_OPENING', '05-kasa-banka-acilis.csv');
  await call('Veri geçişi: hatalı dosya denemesi', 'POST', '/migration/PARTY?dryRun=true', undefined, {
    form: (() => { const f = new FormData(); f.append('file', new Blob([readFileSync(new URL('../demo-data/99-hatali-ornek-cari.csv', import.meta.url))]), '99-hatali-ornek-cari.csv'); return f; })(),
  });

  const units = await call('Birimler', 'GET', '/definitions/units');
  const adet = units?.find((u) => u.code === 'ADET')?.id;
  const party = async (code) => (await call(`Cari ${code}`, 'GET', `/parties?q=${code}&size=5`))?.items?.find((p) => p.code === code);
  const product = async (code) => (await call(`Ürün ${code}`, 'GET', `/products?q=${code}&size=5`))?.items?.find((p) => p.code === code);
  const warehouses = await call('Depolar', 'GET', '/warehouses');
  const merkez = warehouses?.find?.((w) => w.code === 'MERKEZ')?.id;
  const m1 = await party('M-001');
  const m2 = await party('M-002');
  const m4 = await party('M-004');
  const u1 = await product('U-001');
  const u4 = await product('U-004');
  const h1 = await product('H-001');

  const invoices = [];
  const plan = [
    [m1, 40, [{ productId: u1?.id, quantity: 50 }, { productId: u4?.id, quantity: 2 }]],
    [m2, 18, [{ productId: u1?.id, quantity: 120, discountRate: 5 }, { productId: h1?.id, quantity: 6 }]],
    [m4, 5, [{ productId: u4?.id, quantity: 1 }]],
    [m1, 1, [{ description: 'Kurulum ve eğitim hizmeti', quantity: 4, unitId: adet, unitPrice: 1250, vatRate: 20 }]],
    [m2, 0, [{ productId: u1?.id, quantity: 30 }]],
  ];
  as = 'satis';
  for (const [p, ago, lines] of plan) {
    if (!p) continue;
    const inv = await call(`Fatura taslağı ${p.code}`, 'POST', '/invoices', {
      partyId: p.id, issueDate: daysAgo(ago), dueDate: daysAgo(ago - 30), warehouseId: merkez, lines,
    });
    if (inv) invoices.push(inv);
  }
  as = 'muhasebe';
  for (const inv of invoices.slice(0, 4)) {
    await call(`Fatura onayı #${inv.id}`, 'POST', `/invoices/${inv.id}/approve`);
  }
  if (invoices[0]) await call('Fatura gönderimi', 'POST', `/invoices/${invoices[0].id}/send`);
  if (invoices[1]) await call('Fatura gönderimi', 'POST', `/invoices/${invoices[1].id}/send`);

  const kasa = (await call('Hesaplar', 'GET', '/treasury-accounts'))?.find?.((a) => a.code === 'KASA-01');
  if (m1 && kasa) {
    await call('Tahsilat M-001', 'POST', '/payments', {
      direction: 'COLLECTION', method: 'CASH', partyId: m1.id, accountId: kasa.id, paymentDate: daysAgo(0),
      amount: 25000, description: 'Nakit tahsilat', autoAllocate: true,
    });
  }

  const suppliers = readFileSync(new URL('../demo-data/01-cari-kartlar.csv', import.meta.url), 'utf8').split(/\r?\n/)
    .map((l) => l.split(';')).filter((c) => c[0] === 'T-001' || c[0] === 'T-002');
  for (const [i, s] of suppliers.entries()) {
    const doc = await call(`Gelen fatura ${s[0]}`, 'POST', '/inbox', {
      source: 'PAPER', senderTaxId: s[6], senderTitle: s[3], invoiceNo: `GLN2027${String(i + 1).padStart(9, '0')}`,
      issueDate: daysAgo(2 + i), dueDate: daysAgo(-28), lines: [
        { description: i === 0 ? 'A4 Fotokopi Kağıdı 80 gr' : 'Nakliye hizmeti', quantity: i === 0 ? 400 : 1, unitPrice: i === 0 ? 95.5 : 64000, vatRate: 20 },
      ],
    });
    // 76.800 TL limitin üstünde: belge yönetici onayında bekler
    if (i === 1 && doc) await call('Yönetici onayına gönderme', 'POST', `/inbox/${doc.id}/accept`);
  }
  // Kaçak Radarı örnekleri: sessiz zam, benzer mükerrer, faturasız irsaliye, zararına satış, boşta tahsilat
  const u3 = await product('U-003');
  const [t1, t2] = suppliers;
  const receive = (s, invoiceNo, ago, item, quantity, unitPrice) => call(`Gelen fatura ${invoiceNo}`, 'POST', '/inbox', {
    source: 'PAPER', senderTaxId: s[6], senderTitle: s[3], invoiceNo, issueDate: daysAgo(ago), dueDate: daysAgo(ago - 30),
    lines: [{ ...item, quantity, unitPrice, vatRate: 20 }],
  });
  const klasor = { description: 'Klasör Geniş Sırt', sellerItemCode: 'U-003' };
  for (const [no, ago, quantity, price] of [['KLS2027000000101', 45, 100, 22.5], ['KLS2027000000205', 10, 200, 29]]) {
    const doc = await receive(t1, no, ago, klasor, quantity, price);
    if (!doc) continue;
    await call(`Kabul ${no}`, 'POST', `/inbox/${doc.id}/accept`);
    await call(`Alış kaydı ${no}`, 'POST', `/inbox/${doc.id}/register`, { warehouseId: merkez });
  }
  await receive(t2, 'NKL2027000000317', 6, { description: 'Şehir içi nakliye' }, 1, 7400);
  await receive(t2, 'NKL2027000000371', 4, { description: 'Şehir içi nakliye' }, 1, 7400);
  as = 'depo';
  const despatch = await call('İrsaliye M-002', 'POST', '/despatches', {
    direction: 'OUT', partyId: m2?.id, warehouseId: merkez, despatchDate: daysAgo(8), lines: [{ productId: u3?.id, quantity: 60 }],
  });
  if (despatch) await call('İrsaliye onayı', 'POST', `/despatches/${despatch.id}/approve`);
  as = 'satis';
  const cheap = await call('Maliyet altı fatura', 'POST', '/invoices', {
    partyId: m2?.id, issueDate: daysAgo(0), dueDate: daysAgo(-30), warehouseId: merkez,
    lines: [{ productId: u3?.id, quantity: 90, unitPrice: 17.5 }],
  });
  as = 'muhasebe';
  if (cheap) await call('Fatura onayı (maliyet altı)', 'POST', `/invoices/${cheap.id}/approve`);
  if (m4 && kasa) {
    await call('Kapanmamış tahsilat M-004', 'POST', '/payments', {
      direction: 'COLLECTION', method: 'CASH', partyId: m4.id, accountId: kasa.id, paymentDate: daysAgo(3), amount: 1500,
    });
  }
  // Dövizli fatura 42,10 kurdan kesilir, 43,05 kurdan tahsil edilir: 1.140 TL kur farkı (BR-27)
  const usd = await call('Dolar kasası', 'POST', '/treasury-accounts', { code: 'KASA-USD', name: 'Dolar Kasası', accountType: 'CASH', currencyCode: 'USD' });
  as = 'satis';
  const foreign = await call('Dövizli fatura taslağı', 'POST', '/invoices', {
    partyId: m2?.id, issueDate: daysAgo(0), dueDate: daysAgo(-30), currencyCode: 'USD', exchangeRate: 42.1,
    lines: [{ description: 'Yazılım lisansı', quantity: 1, unitId: adet, unitPrice: 1000, vatRate: 20 }],
  });
  as = 'muhasebe';
  let foreignPayment;
  if (usd && foreign) {
    await call('Dövizli fatura onayı', 'POST', `/invoices/${foreign.id}/approve`);
    foreignPayment = await call('Dövizli tahsilat', 'POST', '/payments', {
      direction: 'COLLECTION', method: 'CASH', partyId: m2.id, accountId: usd.id, paymentDate: daysAgo(0), amount: 1200,
      currencyCode: 'USD', exchangeRate: 43.05, allocations: [{ invoiceId: foreign.id, amount: 1200 }],
    });
  }
  await call('Radar taraması', 'POST', '/radar/scan');
  return { invoices, m1, cheap, foreignPayment };
}
