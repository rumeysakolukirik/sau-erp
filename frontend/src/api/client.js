// Backend'in standart yanıt zarfını ({success, data, error, requestId}) çözen ince REST istemcisi.

export class ApiError extends Error {
  constructor({ code, message, details = [], status, requestId }) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.details = details;
    this.status = status;
    this.requestId = requestId;
  }
}

/** Yanıt gövdesinden veriyi çıkarır; hata ise ApiError fırlatır. */
export function unwrap(status, body) {
  if (body && body.success === true) {
    return body.data;
  }
  const error = body?.error ?? {
    code: `HTTP_${status}`,
    message: 'Sunucuya ulaşılamadı veya beklenmeyen bir yanıt alındı',
  };
  throw new ApiError({ ...error, status, requestId: body?.requestId });
}

let auth = { getToken: null, onUnauthorized: null };

/** AuthContext tarafından çağrılır: token sağlayıcı ve 401 durumunda yapılacak iş. */
export function configureAuth({ getToken = null, onUnauthorized = null } = {}) {
  auth = { getToken, onUnauthorized };
}

async function request(method, path, { params, body } = {}) {
  const query = params ? `?${new URLSearchParams(params)}` : '';
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (auth.getToken) {
    headers.Authorization = `Bearer ${await auth.getToken()}`;
  }

  const res = await fetch(`/api/v1${path}${query}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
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
  const res = await fetch(`/api/v1${path}`, { headers });
  if (!res.ok) {
    let json = null;
    try {
      json = await res.json();
    } catch {
      // yoksay
    }
    unwrap(res.status, json);
  }
  return res.text();
}

export const api = {
  getText: (path) => requestText(path),
  get: (path, params) => request('GET', path, { params }),
  post: (path, body) => request('POST', path, { body }),
  put: (path, body) => request('PUT', path, { body }),
  delete: (path) => request('DELETE', path),
};
