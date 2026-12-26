/**
 * Ekran turu: gerçek tarayıcıyla Keycloak'tan giriş yapar, her ekranın tam sayfa görüntüsünü alır ve
 * her ekranda konsol hatası, başarısız API isteği ve hata kutusu olup olmadığını raporlar.
 * Çıktı: e2e/ekranlar/*.png ve e2e/ekranlar/RAPOR.md
 */
import { test } from '@playwright/test';
import { mkdirSync, writeFileSync } from 'node:fs';
import { seedMarket } from './market.mjs';
import { log, seed } from './seed.mjs';

const OUT = new URL('./ekranlar/', import.meta.url).pathname;
mkdirSync(OUT, { recursive: true });
const report = [];

test('ekran turu', async ({ page }) => {
  const data = await seed();
  const market = await seedMarket();
  const api = (p) => `${process.env.API_URL ?? 'http://localhost:8080/api/v1'}${p}`;
  void api;

  let consoleErrors = [];
  let failed = [];
  page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text().slice(0, 300)); });
  page.on('pageerror', (e) => consoleErrors.push(`JS hatası: ${e.message.slice(0, 300)}`));
  page.on('response', (r) => {
    if (r.url().includes('/api/') && r.status() >= 400) failed.push(`${r.status()} ${r.request().method()} ${new URL(r.url()).pathname}`);
  });

  // Giriş (Keycloak)
  await page.goto('/');
  await page.waitForSelector('#username', { timeout: 60_000 });
  await page.screenshot({ path: `${OUT}01-giris-keycloak.png` });
  await page.fill('#username', 'yonetici');
  await page.fill('#password', 'Sifre123!');
  await page.click('#kc-login');
  await page.waitForURL(/localhost:3000/, { timeout: 60_000 });
  await page.waitForSelector('h1', { timeout: 60_000 });

  const party = data.m1?.id;
  const invoice = data.invoices[1]?.id ?? data.invoices[0]?.id;
  const shot = async (file, path, title, after) => {
    consoleErrors = [];
    failed = [];
    await page.goto(path);
    await page.waitForLoadState('networkidle').catch(() => {});
    await page.waitForTimeout(600);
    if (after) await after();
    const alerts = await page.locator('.alert').allInnerTexts().catch(() => []);
    const loading = await page.getByText('Yükleniyor…').count();
    await page.screenshot({ path: `${OUT}${file}.png`, fullPage: true });
    const issues = [...failed.map((f) => `API ${f}`), ...consoleErrors.map((c) => `konsol: ${c}`),
      ...alerts.filter(Boolean).map((a) => `hata kutusu: ${a.replace(/\s+/g, ' ').slice(0, 200)}`),
      ...(loading ? ['"Yükleniyor…" ekranda kaldı'] : [])];
    report.push({ file, title, path, issues });
  };

  await shot('02-ana-sayfa-yonetici-panosu', '/', 'Yönetici panosu');
  await shot('03-cari-liste', '/cari', 'Cari hesaplar');
  if (party) await shot('04b-neden-bu-rakam', `/iz/cari/${party}`, 'Neden bu rakam? Cari bakiyenin hareketleri');
  if (party) await shot('04-cari-detay-ekstre', `/cari/${party}`, 'Cari detay, risk ve ekstre');
  await shot('05-cari-yeni', '/cari/yeni', 'Yeni cari formu');
  await shot('06-urunler', '/stok/urunler', 'Ürünler');
  await shot('07-stok-durumu', '/stok/durum', 'Stok durumu');
  await shot('08-depolar', '/stok/depolar', 'Depolar');
  await shot('09-irsaliyeler', '/irsaliyeler', 'İrsaliyeler');
  await shot('10-satis-faturalari', '/faturalar', 'Satış faturaları');
  if (invoice) await shot('11-fatura-detay', `/faturalar/${invoice}`, 'Fatura detayı (e-Fatura/e-Arşiv, durum)');
  await shot('12-fatura-yeni', '/faturalar/yeni', 'Yeni satış faturası');
  await shot('13-gelen-faturalar', '/gelen-kutusu', 'Gelen faturalar (fatura kabul)');
  const inboxLink = page.locator('a[href^="/gelen-kutusu/"]').filter({ hasText: 'GLN2027000000002' }).first();
  if (await inboxLink.count()) {
    const href = await inboxLink.getAttribute('href');
    await shot('14-gelen-fatura-detay', href, 'Gelen fatura: onay adımları, kontroller ve karar');
  }
  await shot('15-tahsilat-odeme', '/finans/fisler', 'Tahsilat / ödeme fişleri');
  if (data.foreignPayment) await shot('15b-kur-farki', `/finans/fisler/${data.foreignPayment.id}`, 'Dövizli tahsilat ve kur farkı');
  await shot('16-kasa-banka', '/finans/hesaplar', 'Kasa ve banka');
  await shot('17-cek-senet', '/finans/cekler', 'Çek ve senet');
  await shot('18-yaslandirma', '/finans/yaslandirma', 'Alacak yaşlandırma');
  await shot('19-raporlar-satis', '/raporlar', 'Raporlar: satış');
  await shot('20-raporlar-kdv', '/raporlar', 'Raporlar: KDV özeti', async () => {
    await page.getByRole('button', { name: 'KDV özeti' }).click();
    await page.waitForLoadState('networkidle').catch(() => {});
    await page.waitForTimeout(400);
  });
  await shot('21-raporlar-efatura', '/raporlar', 'Raporlar: e-Fatura durumu', async () => {
    await page.getByRole('button', { name: 'e-Fatura durumu' }).click();
    await page.waitForLoadState('networkidle').catch(() => {});
    await page.waitForTimeout(400);
  });
  await shot('22-veri-gecisi', '/veri-gecisi', 'Veri geçişi');
  await shot('23-tanimlar', '/tanimlar', 'Tanımlar');
  await shot('24-parametre-merkezi', '/parametreler', 'Parametre Merkezi');
  await shot('25-e-postalar', '/e-postalar', 'E-postalar');
  await shot('26-bildirim-ayarlari', '/bildirimler', 'Bildirim ayarlarım');
  await shot('27-kacak-radari', '/radar', 'Kaçak Radarı', async () => {
    await page.getByRole('button', { name: 'Sessiz zam' }).first().click();
    await page.getByText('Önerilen adım').waitFor();
  });
  await shot('28-raporlar-karlilik', '/raporlar', 'Raporlar: kârlılık', async () => {
    await page.getByRole('button', { name: 'Kârlılık' }).click();
    await page.waitForLoadState('networkidle').catch(() => {});
    await page.waitForTimeout(400);
  });
  if (data.cheap) await shot('29-maliyet-alti-uyarisi', `/faturalar/${data.cheap.id}`, 'Fatura detayı: maliyet altı satış uyarısı');

  // Market zinciri senaryosu
  await shot('30-partiler-ve-skt', '/stok/partiler', 'Partiler ve son kullanma tarihleri');
  await shot('31-transferler', '/stok/transferler', 'Şubeler arası transferler');
  if (market.proposal) await shot('32-transfer-onerisi', `/stok/transferler/${market.proposal.id}`, 'Transfer önerisi: hesap ve onay adımları');
  if (market.milk) await shot('33-transfer-eksik-teslim', `/stok/transferler/${market.milk.id}`, 'Transfer: eksik teslim');
  await shot('34-gun-sonu-satisi', '/stok/gun-sonu', 'Gün sonu satışı');
  await shot('35-radar-elde-kalacak-mal', '/radar', 'Kaçak Radarı: tarihi geçecek mal', async () => {
    await page.getByRole('button', { name: 'Tarihi yaklaşan stok' }).first().click();
    await page.getByText('Önerilen adım').waitFor();
  });
  await shot('36-fatura-klavyeyle', '/faturalar/yeni', 'Yeni fatura: iki kalem yalnızca klavyeyle', async () => {
    const key = (k) => page.keyboard.press(k);
    await page.keyboard.type('B-101');
    await key('Enter'); // sonuç gelmeden basılır: barkod okuyucu gibi
    await page.locator('.selected').waitFor();
    await page.getByRole('button', { name: '+ Kalem' }).focus();
    await key('Tab');
    for (const [code, quantity, count] of [['G-001', '6', 2], ['G-004', '3', 3]]) {
      await page.keyboard.type(code);
      await key('Enter');
      await page.locator('.selected').nth(count - 1).waitFor();
      await page.keyboard.type(quantity);
      await key('Enter');
    }
    await page.getByLabel(/^Ürün 3/).waitFor();
  });
});

test.afterAll(() => {
  const lines = ['# Ekran turu raporu', '', '## Demo verisi', '', ...log.map((l) => `- ${l}`), '', '## Ekranlar', '',
    '| Görüntü | Ekran | Sorun |', '|---|---|---|'];
  for (const r of report) {
    lines.push(`| ${r.file}.png | ${r.title} (\`${r.path}\`) | ${r.issues.length ? r.issues.map((i) => i.replace(/\|/g, '/')).join('<br>') : '✅'} |`);
  }
  writeFileSync(`${OUT}RAPOR.md`, `${lines.join('\n')}\n`);
});
