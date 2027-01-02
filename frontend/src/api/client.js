// Backend'in standart yanıt zarfını ({success, data, error, requestId}) çözen ince REST istemcisi.

export class ApiError extends Error {
  constructor({ code, message, details = [], status, requestId, traceId }) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.details = details;
    this.status = status;
    this.requestId = requestId;
    // OpenSearch Dashboards'ta bu isteğin log ve trace kayıtlarını bulmak için
    this.traceId = traceId;
  }
}

/** Yanıt gövdesinden veriyi çıkarır; hata ise ApiError fırlatır. */
export function unwrap(status, body) {
  if (body && body.success === true) {
    return body.data;
  }
  const error = body?.error ?? {
    code: `HTTP_${status}`,
    // 413'ü backend değil nginx döner (frontend/nginx.conf); gövdesi JSON değildir
    message: status === 413
      ? 'Dosya çok büyük: en fazla 10 MB yüklenebilir'
      : 'Sunucuya ulaşılamadı veya beklenmeyen bir yanıt alındı',
  };
  throw new ApiError({ ...error, status, requestId: body?.requestId, traceId: body?.traceId });
}

let auth = { getToken: null, onUnauthorized: null };

/** AuthContext tarafından çağrılır: token sağlayıcı ve 401 durumunda yapılacak iş. */
export function configureAuth({ getToken = null, onUnauthorized = null } = {}) {
  auth = { getToken, onUnauthorized };
}

/**
 * Bağlantı kesilince tarayıcının kendi dilindeki TypeError'ı ("Failed to fetch", "Load failed"…) Türkçe ApiError'a çevirir.
 * İptal edilen istek (AbortError) hata değildir, olduğu gibi geçer.
 */
async function received(promise) {
  try {
    return await promise;
  } catch (error) {
    if (!(error instanceof TypeError)) throw error;
    throw new ApiError({
      code: 'NETWORK_ERROR',
      message: 'Sunucuya ulaşılamadı. İnternet bağlantınızı kontrol edip yeniden deneyin.',
    });
  }
}

const send = (url, options) => received(fetch(url, options));

async function request(method, path, { params, body, signal, idempotencyKey } = {}) {
  const query = params ? `?${new URLSearchParams(params)}` : '';
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
  if (auth.getToken) {
    headers.Authorization = `Bearer ${await auth.getToken()}`;
  }

  const res = await send(`/api/v1${path}${query}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    signal,
  });

  if (res.status === 401 && auth.onUnauthorized) {
    auth.onUnauthorized();
  }

  let json = null;
  try {
    json = await res.json();
  } catch {
    // gövde JSON değil (ör. proxy hatası) — unwrap genel hata üretir
  }
  return unwrap(res.status, json);
}

/** JSON olmayan yanıtlar (ör. UBL XML) için: metni döner, hata durumunda ApiError fırlatır. */
async function requestText(path) {
  const headers = {};
  if (auth.getToken) headers.Authorization = `Bearer ${await auth.getToken()}`;
  const res = await send(`/api/v1${path}`, { headers });
  if (!res.ok) {
    let json = null;
    try {
      json = await res.json();
    } catch {
      // yoksay
    }
    unwrap(res.status, json);
  }
  return received(res.text());
}

/** Dosya yükleme (multipart/form-data, alan adı "file"). */
async function upload(path, file, params) {
  const headers = { Accept: 'application/json' };
  if (auth.getToken) headers.Authorization = `Bearer ${await auth.getToken()}`;
  const form = new FormData();
  form.append('file', file);
  const query = params ? `?${new URLSearchParams(params)}` : '';
  const res = await send(`/api/v1${path}${query}`, { method: 'POST', headers, body: form });
  let json = null;
  try {
    json = await res.json();
  } catch {
    // yoksay
  }
  return unwrap(res.status, json);
}

/** Korumalı dosyayı yeni sekmede açar (token başlıkla gönderildiği için doğrudan link kullanılamaz). */
async function openBlob(path) {
  const headers = {};
  if (auth.getToken) headers.Authorization = `Bearer ${await auth.getToken()}`;
  const res = await send(`/api/v1${path}`, { headers });
  if (!res.ok) unwrap(res.status, await res.json().catch(() => null));
  const url = URL.createObjectURL(await received(res.blob()));
  window.open(url, '_blank', 'noopener');
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

/** Korumalı dosyayı indirir (CSV, ZIP); dosya adı sunucunun Content-Disposition başlığından alınır. */
async function download(path, params, fallbackName = 'dosya') {
  const headers = {};
  if (auth.getToken) headers.Authorization = `Bearer ${await auth.getToken()}`;
  const query = params ? `?${new URLSearchParams(params)}` : '';
  const res = await send(`/api/v1${path}${query}`, { headers });
  if (!res.ok) {
    let json = null;
    try {
      json = await res.json();
    } catch {
      // yoksay
    }
    unwrap(res.status, json);
  }
  const disposition = res.headers.get('Content-Disposition') ?? '';
  const match = /filename\*=UTF-8''([^;]+)/i.exec(disposition) ?? /filename="?([^";]+)"?/i.exec(disposition);
  const url = URL.createObjectURL(await received(res.blob()));
  const a = document.createElement('a');
  a.href = url;
  a.download = match ? decodeURIComponent(match[1]) : fallbackName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

export const api = {
  getText: (path) => requestText(path),
  upload,
  download,
  openBlob,
  /** signal verilirse istek yarıda kesilebilir (bkz. useApi). */
  get: (path, params, { signal } = {}) => request('GET', path, { params, signal }),
  /** idempotencyKey verilirse sunucu aynı isteği ikinci kez kaydetmez (bkz. newIdempotencyKey). */
  post: (path, body, { idempotencyKey } = {}) => request('POST', path, { body, idempotencyKey }),
  put: (path, body) => request('PUT', path, { body }),
  delete: (path) => request('DELETE', path),
};
