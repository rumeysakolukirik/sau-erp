/**
 * Tahsilat koruması gerçek tarayıcıda: çift tıklama ve kopan bağlantı ikinci fiş açmamalı.
 * Kayıtları ekranlar.spec.mjs yükler; dosya adı sırası gereği ondan sonra çalışır.
 */
import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await page.fill('#username', 'muhasebe');
  await page.fill('#password', 'Sifre123!');
  await page.click('#kc-login');
  await page.locator('h1').waitFor();
});

test('tahsilatta çift tıklama ve kopan bağlantı ikinci fiş açmaz', async ({ page }) => {
  const sent = [];
  let drop = false;
  await page.route('**/api/v1/payments', async (route) => {
    if (route.request().method() !== 'POST') return route.continue();
    const res = await route.fetch();
    sent.push({ key: route.request().headers()['idempotency-key'], id: (await res.json()).data?.id });
    if (drop) return route.abort(); // fiş yazıldı ama yanıt ekrana ulaşmadı
    return route.fulfill({ response: res });
  });
  const fill = async (amount) => {
    await page.goto('/finans/fisler/yeni');
    await page.getByLabel(/Müşteri/).fill('B-101');
    await page.getByText(/B-101/).last().click();
    await page.getByLabel(/Tutar/).fill(amount);
    await page.getByLabel(/Kasa/).selectOption({ index: 1 });
  };

  await fill('1.11');
  await page.getByRole('button', { name: 'Kaydet' }).dblclick();
  await expect(page).toHaveURL(/\/finans\/fisler\/\d+$/);
  expect(sent).toHaveLength(1);

  drop = true;
  await fill('2.22');
  await page.getByRole('button', { name: 'Kaydet' }).click();
  await expect(page.locator('.alert')).toBeVisible();
  drop = false;
  await page.getByRole('button', { name: 'Kaydet' }).click();
  await expect(page).toHaveURL(/\/finans\/fisler\/\d+$/);
  expect(sent).toHaveLength(3);
  expect(sent[2]).toEqual(sent[1]);
  expect(sent[1].key).not.toBe(sent[0].key);
});
