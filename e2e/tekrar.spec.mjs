/**
 * Kayıttan sonra açık kalan formlarda çift kayıt koruması: çift tıklama ve kopan bağlantı ikinci kayıt açmamalı,
 * art arda girilen iki gerçek kayıt ise engellenmemeli. Kayıtları ekranlar.spec.mjs yükler.
 */
import { expect, test } from '@playwright/test';

async function login(page, username) {
  await page.goto('/');
  await page.fill('#username', username);
  await page.fill('#password', 'Sifre123!');
  await page.click('#kc-login');
  await page.locator('h1').waitFor();
}

/** Formu üç kez kaydeder: çift tıklama, yanıtı kopan istek ve yeniden denemesi, ardından yeni bir kayıt. */
async function checkForm(page, { url, form, button, fill, resultOf }) {
  const sent = [];
  let drop = false;
  await page.route(url, async (route) => {
    if (route.request().method() !== 'POST') return route.continue();
    const res = await route.fetch();
    sent.push({ key: route.request().headers()['idempotency-key'], status: res.status(), id: resultOf((await res.json()).data) });
    if (drop) return route.abort(); // kayıt yazıldı ama yanıt ekrana ulaşmadı
    return route.fulfill({ response: res });
  });
  const save = form.getByRole('button', { name: button });
  const amount = await fill('1.11');
  await save.dblclick();
  await expect(amount).toHaveValue('');
  expect(sent).toHaveLength(1);

  drop = true;
  await fill('2.22');
  await save.click();
  await expect(page.locator('.alert')).toBeVisible();
  await expect(amount).toHaveValue('2.22');
  drop = false;
  await save.click();
  await expect(amount).toHaveValue('');

  await fill('2.22'); // aynı bilgilerle ama bilerek girilen yeni kayıt
  await save.click();
  await expect(amount).toHaveValue('');

  expect(sent.map((s) => s.status)).toEqual([201, 201, 201, 201]);
  expect(sent[2]).toEqual(sent[1]);
  expect(new Set(sent.map((s) => s.id)).size).toBe(3);
}

const card = (page, title) => page.locator('section.card', { has: page.getByRole('heading', { name: title, exact: true }) });

test('virmanda çift tıklama ve kopan bağlantı ikinci kayıt açmaz', async ({ page }) => {
  await login(page, 'muhasebe');
  // para birimi aynı başka hesabı olan ilk hesap
  await page.goto('/finans/hesaplar');
  const links = page.locator('main a[href^="/finans/hesaplar/"]');
  await links.first().waitFor();
  const hrefs = await links.evaluateAll((as) => as.map((a) => a.getAttribute('href')));
  const form = card(page, 'Virman');
  const target = form.getByLabel('Hedef hesap');
  for (const href of hrefs) {
    await page.goto(href);
    await form.waitFor();
    await page.waitForLoadState('networkidle');
    if (await target.locator('option').count() > 1) break;
  }
  await checkForm(page, {
    url: '**/api/v1/treasury-accounts/transfers', form, button: 'Aktar', resultOf: (d) => d?.transferGroup,
    fill: async (value) => {
      await target.selectOption({ index: 1 });
      const amount = form.getByLabel('Tutar');
      await amount.fill(value);
      return amount;
    },
  });
});

test('elle cari harekette çift tıklama ve kopan bağlantı ikinci kayıt açmaz', async ({ page }) => {
  await login(page, 'muhasebe');
  await page.goto('/cari');
  await page.locator('main a[href^="/cari/"]:not([href="/cari/yeni"])').first().click();
  const form = card(page, 'Elle hareket (açılış / düzeltme)');
  await checkForm(page, {
    url: '**/api/v1/parties/*/transactions', form, button: 'Hareketi kaydet', resultOf: (d) => d?.id,
    fill: async (value) => {
      const amount = form.getByLabel(/Tutar/);
      await amount.fill(value);
      await form.getByLabel(/Açıklama/).fill('Çift kayıt denemesi');
      return amount;
    },
  });
});

test('stok girişinde çift tıklama ve kopan bağlantı ikinci kayıt açmaz', async ({ page }) => {
  await login(page, 'depo');
  await page.goto('/stok/islemler');
  const form = card(page, 'Açılış / sayım farkı');
  await form.getByLabel(/Ürün/).fill('U-001');
  await form.getByText(/U-001/).last().click();
  await form.getByLabel(/Depo/).selectOption({ index: 1 });
  await checkForm(page, {
    url: '**/api/v1/stock/movements', form, button: 'Hareketi kaydet', resultOf: (d) => d?.id,
    fill: async (value) => {
      const amount = form.getByLabel(/Miktar/);
      await amount.fill(value);
      await form.getByLabel(/Açıklama/).fill('Çift kayıt denemesi');
      return amount;
    },
  });
});
