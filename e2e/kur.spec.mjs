/**
 * Kur önerisi gerçek tarayıcıda. Öneri yanıtı testte verilir: sonuç o günkü TCMB kuruna ve internete bağlı olmasın.
 */
import { expect, test } from '@playwright/test';

const RATES = { '2026-12-28': 42.1, '2026-12-29': 43.05 };

test.beforeEach(async ({ page }) => {
  await page.route('**/api/v1/definitions/exchange-rates/suggestion**', (route) => {
    const query = new URL(route.request().url()).searchParams;
    const rate = query.get('currency') === 'USD' ? RATES[query.get('date')] : undefined;
    return route.fulfill({ json: { success: true, ...(rate && { data: { currencyCode: 'USD', rateDate: '2026-12-25', rate } }) } });
  });
  await page.goto('/');
  await page.fill('#username', 'muhasebe');
  await page.fill('#password', 'Sifre123!');
  await page.click('#kc-login');
  await page.locator('h1').waitFor();
});

for (const [title, path, dateLabel] of [
  ['faturada', '/faturalar/yeni', /Fatura tarihi|Düzenleme tarihi|Tarih/],
  ['tahsilatta', '/finans/fisler/yeni', /Tarih/],
]) {
  test(`${title} kur önerilir, elle yazılan kur korunur`, async ({ page }) => {
    await page.goto(path);
    const rate = page.getByLabel(/^Kur/);
    const date = page.getByLabel(dateLabel).first();
    await date.fill('2026-12-28');
    await page.getByLabel('Para birimi').selectOption('USD');
    await expect(rate).toHaveValue('42.1');

    await date.fill('2026-12-29'); // dokunulmamış öneri tarihle birlikte değişir
    await expect(rate).toHaveValue('43.05');

    await rate.fill('41.5');
    await date.fill('2026-12-28');
    await expect(page.getByText('42,1')).toBeVisible();
    await expect(rate).toHaveValue('41.5');
    await page.getByRole('button', { name: 'Bu kuru kullan' }).click();
    await expect(rate).toHaveValue('42.1');

    await page.getByLabel('Para birimi').selectOption('EUR'); // öneri yok: eski kur kalmaz, kutu elle girişe açık
    await expect(page.getByText('kuru elle yazın')).toBeVisible();
    await expect(rate).toHaveValue('');
    await rate.fill('50');
    await expect(rate).toHaveValue('50');
  });
}
