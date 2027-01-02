/**
 * Gezinme denetimi: çöken sayfa, komut paleti, istek iptali ve koyu tema gerçek tarayıcıda denenir.
 * Kayıtları ekranlar.spec.mjs yükler; dosya adı sırası gereği ondan sonra çalışır.
 */
import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await page.fill('#username', 'yonetici');
  await page.fill('#password', 'Sifre123!');
  await page.click('#kc-login');
  await page.locator('h1').waitFor();
});

test('çöken sayfada menü çalışır ve iz numarası görünür', async ({ page }) => {
  await page.route('**/api/v1/regions**', (route) => route.fulfill({ json: { success: true, data: { bozuk: true } } }));
  await page.route('**/api/v1/warehouses', (route) => route.fulfill({ json: { success: true, data: { bozuk: true } } }));
  await page.getByRole('link', { name: 'Depolar ve Şubeler' }).click();
  await expect(page.getByRole('heading', { name: 'Bu sayfa açılamadı' })).toBeVisible();
  await expect(page.locator('.page-error code')).toHaveText(/^[0-9a-f]{32}$/);

  await page.getByRole('link', { name: 'Cari Hesaplar' }).click();
  await expect(page.getByRole('heading', { name: 'Cari Hesaplar' })).toBeVisible();
  await expect(page.locator('.page-error')).toHaveCount(0);
});

test('sayfa paketi inmezse yenileme önerilir', async ({ page }) => {
  await page.route(/PartyListPage/, (route) => route.abort());
  await page.getByRole('link', { name: 'Cari Hesaplar' }).click();
  await expect(page.getByRole('heading', { name: 'Sayfa indirilemedi' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Ana Sayfa' })).toBeVisible();
});

test('Ctrl+K ile ekran, ürün ve cari klavyeyle açılır', async ({ page }) => {
  const box = page.getByRole('combobox', { name: 'Ekran, cari, ürün veya fatura ara' });
  await page.keyboard.press('Control+k');
  await expect(box).toBeFocused();
  await page.keyboard.type('kacak');
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/radar$/);

  for (const [code, url] of [['G-001', /\/stok\/urunler\/\d+$/], ['B-101', /\/cari\/\d+$/]]) {
    await page.keyboard.press('Control+k');
    await page.keyboard.type(code);
    await page.getByRole('option').filter({ hasText: code }).waitFor();
    await page.keyboard.press('Enter');
    await expect(page).toHaveURL(url);
  }

  await page.keyboard.press('Control+k');
  await page.keyboard.press('Escape');
  await expect(box).toHaveCount(0);
});

test('yeni arama başlayınca eski istek iptal edilir', async ({ page }) => {
  const cancelled = [];
  page.on('requestfailed', (r) => cancelled.push(new URL(r.url()).searchParams.get('q')));
  await page.route('**/api/v1/products?**q=yavas**', async (route) => {
    await new Promise((done) => setTimeout(done, 3000));
    await route.continue().catch(() => {});
  });
  await page.getByRole('link', { name: 'Ürünler', exact: true }).click();
  const search = page.locator('.filters input').first();
  await search.fill('yavas');
  const slow = page.waitForRequest(/q=yavas/);
  await search.press('Enter');
  await slow;
  await search.fill('G-001');
  await search.press('Enter');
  await expect(page.getByRole('link', { name: 'G-001' })).toBeVisible();
  // Tarayıcının iptal bildirimi yeni sonuçla yarışır, birkaç milisaniye sonra gelebilir.
  // Süre, yavaş yanıtın 3 saniyesinden kısa: iptal edilmeyen istek testi yine düşürür.
  await expect.poll(() => cancelled, { timeout: 2000 }).toContain('yavas');
});

test('koyu tema seçimi sayfa yenilenince korunur', async ({ page }) => {
  const html = page.locator('html');
  await page.getByRole('button', { name: 'Koyu temaya geç' }).click();
  await expect(html).toHaveAttribute('data-theme', 'dark');
  await page.reload();
  await page.locator('h1').waitFor();
  await expect(html).toHaveAttribute('data-theme', 'dark');
  await page.getByRole('button', { name: 'Açık temaya geç' }).click();
  await expect(html).not.toHaveAttribute('data-theme', 'dark');
});

test('liste filtresi kayda girip dönünce, geri tuşunda ve yenilemede korunur', async ({ page }) => {
  const q = page.getByPlaceholder('Kod, unvan, ad soyad veya VKN/TCKN');
  const filtered = /\/cari\?q=B-101&active=$/;
  const row = page.getByRole('link', { name: 'B-101', exact: true });
  await page.goto('/cari');
  await q.fill('B-101');
  await page.locator('form.filters select').nth(1).selectOption('');
  await page.getByRole('button', { name: 'Ara', exact: true }).click();
  await expect(page).toHaveURL(filtered);

  await row.click();
  await expect(page).toHaveURL(/\/cari\/\d+$/);
  await page.locator('.page-head a[href^="/cari?"]').click();
  await expect(page).toHaveURL(filtered);
  await expect(q).toHaveValue('B-101');

  await row.click();
  await expect(page).toHaveURL(/\/cari\/\d+$/);
  await page.goBack();
  await expect(page).toHaveURL(filtered);
  await page.reload();
  await expect(q).toHaveValue('B-101');
  await expect(page.locator('form.filters select').nth(1)).toHaveValue('');
  await expect(row).toBeVisible();

  // Menüden açılan liste filtresizdir, kutular da boşalır
  await page.getByRole('link', { name: 'Cari Hesaplar' }).click();
  await expect(page).toHaveURL(/\/cari$/);
  await expect(q).toHaveValue('');
});

test('kaydedilmemiş faturadan çıkarken sorulur', async ({ page }) => {
  const dialog = page.getByRole('dialog', { name: 'Kaydedilmemiş değişiklikler var' });
  const leave = () => page.getByRole('link', { name: 'Cari Hesaplar' }).click();
  await page.goto('/faturalar/yeni');
  await page.getByRole('button', { name: '+ Kalem' }).waitFor();
  const note = page.getByLabel('Not');

  await note.fill('Acil');
  await leave();
  await expect(dialog).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(note).toHaveValue('Acil');

  await leave();
  await dialog.getByRole('button', { name: 'Kaydetmeden çık' }).click();
  await expect(page).toHaveURL(/\/cari$/);

  await page.goBack();
  await note.fill('Acil');
  await note.fill('');
  await leave();
  await expect(page).toHaveURL(/\/cari$/);

  // Kayıttan sonra ayrıntı sayfasına sorulmadan geçilir
  await page.route('**/api/v1/invoices', (route) => (route.request().method() === 'POST'
    ? route.fulfill({ json: { success: true, data: { id: 1 } } }) : route.continue()));
  await page.goto('/faturalar/yeni');
  await note.fill('Acil');
  await page.getByRole('button', { name: 'Taslağı kaydet' }).click();
  await expect(page).toHaveURL(/\/faturalar\/1$/);
  await expect(dialog).toBeHidden();
});
