// Saf JS (React Native bağımlılığı yok): birim testleri Node'da çalışır.
// Backend'in standart yanıt zarfını ({success, data, error, requestId, traceId}) çözer — web ile aynı sözleşme.

export class ApiError extends Error {
  constructor({ code, message, details = [], status, requestId, traceId }) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.details = details;
    this.status = status;
    this.requestId = requestId;
    this.traceId = traceId;
  }
}

export function unwrap(status, body) {
  if (body && body.success === true) return body.data;
  const error = body?.error ?? {
    code: status === 0 ? 'NETWORK' : `HTTP_${status}`,
    message: status === 0 ? 'Sunucuya ulaşılamadı. Ağ bağlantısını ve sunucu adresini kontrol edin.' : 'Beklenmeyen bir yanıt alındı',
  };
  throw new ApiError({ ...error, status, requestId: body?.requestId, traceId: body?.traceId });
}

export function buildUrl(base, path, params) {
  const clean = Object.entries(params ?? {}).filter(([, v]) => v !== undefined && v !== null && v !== '');
  const query = clean.length ? `?${new URLSearchParams(clean.map(([k, v]) => [k, String(v)]))}` : '';
  return `${base.replace(/\/$/, '')}/api/v1${path}${query}`;
}

/** fetch tabanlı istek; getToken ve onUnauthorized dışarıdan verilir (test edilebilirlik için). */
export function createClient({ baseUrl, getToken, onUnauthorized, fetchImpl = fetch }) {
  async function request(method, path, { params, body, idempotencyKey } = {}) {
    const headers = { Accept: 'application/json' };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
    const token = getToken ? await getToken() : null;
    if (token) headers.Authorization = `Bearer ${token}`;
    let res;
    try {
      res = await fetchImpl(buildUrl(baseUrl, path, params), {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
      });
    } catch {
      return unwrap(0, null);
    }
    let json = null;
    try {
      json = await res.json();
    } catch {
      // JSON değil
    }
    try {
      return unwrap(res.status, json);
    } catch (error) {
      if (res.status === 401 && onUnauthorized) onUnauthorized(error);
      throw error;
    }
  }
  return {
    get: (path, params) => request('GET', path, { params }),
    /** idempotencyKey verilirse sunucu aynı isteği ikinci kez kaydetmez. */
    post: (path, body, { idempotencyKey } = {}) => request('POST', path, { body, idempotencyKey }),
  };
}
