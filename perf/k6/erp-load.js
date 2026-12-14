/**
 * SAÜ ERP — k6 yük testi (spec §9: normal yük altında yanıt < 2 sn).
 *
 * setup(): Keycloak'tan token alır, veri geçişi API'si ile 2.000 cari ve demo ürünleri yükler
 *          (aynı zamanda toplu aktarımın süresini ölçer).
 * yük:     60 sn boyunca saniyede 30 istek; cari arama/detay, ürün, fatura listesi, pano ve satış raporu.
 * eşikler: hata oranı < %1, p95 < 500 ms, p99 < 2 sn; pano ve rapor ayrıca p95 < 1 sn.
 *
 * Çalıştırma (backend + Keycloak ayakta): docker run --rm --network host -v "$PWD":/src grafana/k6:1.8.3 run /src/perf/k6/erp-load.js
 */
import http from 'k6/http';
import { check, fail, group } from 'k6';
import { textSummary } from 'https://jslib.k6.io/k6-summary/0.1.0/index.js';

const API = __ENV.API_URL || 'http://localhost:8080/api/v1';
const KC = __ENV.KEYCLOAK_URL || 'http://localhost:8180';
const PARTIES = Number(__ENV.PARTY_COUNT || 2000);
const PRODUCTS_CSV = open('../../demo-data/02-urun-kartlari.csv');

export const options = {
  scenarios: {
    browse: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RATE || 30),
      timeUnit: '1s',
      duration: __ENV.DURATION || '60s',
      preAllocatedVUs: 20,
      maxVUs: 60,
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{phase:load}': ['p(95)<500', 'p(99)<2000'],
    'http_req_duration{endpoint:dashboard}': ['p(95)<1000'],
    'http_req_duration{endpoint:sales-report}': ['p(95)<1000'],
    checks: ['rate>0.99'],
  },
  setupTimeout: '120s',
};

/** Kontrol hanesi tutan VKN (TaxIdValidator ile aynı algoritma). */
function vkn(nine) {
  let sum = 0;
  for (let i = 0; i < 9; i++) {
    const t = (Number(nine[i]) + 9 - i) % 10;
    let v = (t * 2 ** (9 - i)) % 9;
    if (t !== 0 && v === 0) v = 9;
    sum += v;
  }
  return nine + String((10 - (sum % 10)) % 10);
}

function token() {
  const res = http.post(`${KC}/realms/erp/protocol/openid-connect/token`, {
    grant_type: 'password', client_id: 'erp-ci', client_secret: 'erp-ci-secret',
    username: __ENV.ERP_USER || 'yonetici', password: __ENV.ERP_PASSWORD || 'Sifre123!',
  }, { tags: { phase: 'setup' } });
  if (res.status !== 200) fail(`token alınamadı: ${res.status} ${res.body}`);
  return res.json('access_token');
}

function importCsv(auth, entity, name, csv) {
  const res = http.post(`${API}/migration/${entity}?dryRun=false`,
    { file: http.file(csv, name, 'text/csv') },
    { headers: auth, tags: { phase: 'setup' }, timeout: '120s' });
  const status = res.status === 200 ? res.json('data.status') : `HTTP ${res.status}`;
  console.log(`${entity}: ${status} (${res.timings.duration.toFixed(0)} ms) ${res.status === 200 ? res.json('data.failureMessage') || '' : res.body}`);
  return res;
}

export function setup() {
  const auth = { Authorization: `Bearer ${token()}` };
  const run = Date.now().toString(36).toUpperCase();
  const lines = ['kod;rol;tip;unvan;vkn_tckn;vade_gun;risk_limiti'];
  for (let i = 0; i < PARTIES; i++) {
    const nine = String(700000000 + (Date.now() % 90000) * 1000 + i).slice(-9);
    lines.push(`PERF-${run}-${String(i).padStart(4, '0')};MUSTERI;TUZEL;Performans Müşteri ${i} Ltd. Şti.;${vkn(nine)};30;100000`);
  }
  const partyImport = importCsv(auth, 'PARTY', `perf-${run}.csv`, lines.join('\n'));
  check(partyImport, {
    [`${PARTIES} cari tek pakette aktarıldı`]: (r) => r.status === 200 && r.json('data.status') === 'IMPORTED',
    'toplu aktarım < 10 sn': (r) => r.timings.duration < 10000,
  });
  importCsv(auth, 'PRODUCT', 'urunler.csv', PRODUCTS_CSV);   // ikinci çalıştırmada "zaten var" — sorun değil

  const list = http.get(`${API}/parties?q=PERF-${run}&size=100`, { headers: auth, tags: { phase: 'setup' } });
  const ids = list.status === 200 ? list.json('data.items').map((p) => p.id) : [];
  if (ids.length === 0) fail('setup: cari listesi boş');
  return { token: auth.Authorization, ids, run };
}

const pick = (a) => a[Math.floor(Math.random() * a.length)];
const year = new Date().getFullYear();

export default function (data) {
  const params = (endpoint) => ({ headers: { Authorization: data.token }, tags: { phase: 'load', endpoint } });
  const ok = (r) => r.status === 200;
  const n = Math.random();
  group('ERP', () => {
    if (n < 0.30) {
      check(http.get(`${API}/parties?q=${encodeURIComponent(`Performans ${Math.floor(Math.random() * 200)}`)}&size=20`, params('party-search')), { 'cari arama 200': ok });
    } else if (n < 0.50) {
      check(http.get(`${API}/parties/${pick(data.ids)}`, params('party-detail')), { 'cari detay 200': ok });
    } else if (n < 0.65) {
      check(http.get(`${API}/products?q=U-&size=20`, params('products')), { 'ürün listesi 200': ok });
    } else if (n < 0.80) {
      check(http.get(`${API}/invoices?size=20`, params('invoices')), { 'fatura listesi 200': ok });
    } else if (n < 0.90) {
      check(http.get(`${API}/reports/dashboard`, params('dashboard')), { 'pano 200': ok });
    } else {
      check(http.get(`${API}/reports/sales?from=${year}-01-01&to=${year}-12-31&groupBy=party`, params('sales-report')),
        { 'satış raporu 200': ok });
    }
  });
}

export function handleSummary(data) {
  return {
    stdout: textSummary(data, { indent: ' ', enableColors: false }),
    'sonuc.json': JSON.stringify(data, null, 2),
  };
}
