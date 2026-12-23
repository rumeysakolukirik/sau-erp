import { Component } from 'react';
import { api } from '../api/client.js';
import { isChunkError } from '../utils/chunkError.js';

/**
 * Bir sayfa çizilirken hata verirse yalnızca sayfa alanında uyarı gösterir; menü çalışmaya devam eder.
 * Hata sunucuya bildirilir, dönen iz numarası ekrana yazılır: OpenSearch'te bu numarayla kayıt bulunur.
 * Layout, key olarak adresi verir: başka sayfaya geçilince uyarı kendiliğinden kalkar.
 */
export default class ErrorBoundary extends Component {
  state = { error: null, traceId: null };

  static getDerivedStateFromError(error) {
    return { error };
  }

  componentDidCatch(error, info) {
    if (isChunkError(error)) return;
    api
      .post('/client-errors', {
        message: String(error?.message ?? error).slice(0, 500),
        path: window.location.pathname.slice(0, 200),
        component: (info?.componentStack ?? '').trim().slice(0, 1000),
      })
      .then((res) => this.setState({ traceId: res.traceId }))
      .catch(() => {}); // bildirim de başarısızsa uyarı iz numarası olmadan kalır
  }

  render() {
    const { error, traceId } = this.state;
    if (!error) return this.props.children;
    const outdated = isChunkError(error);
    return (
      <section className="card page-error" role="alert">
        <h1>{outdated ? 'Sayfa indirilemedi' : 'Bu sayfa açılamadı'}</h1>
        <p>
          {outdated
            ? 'Bağlantı kesilmiş veya uygulamanın yeni sürümü yüklenmiş olabilir. Sayfayı yenileyin.'
            : 'Beklenmeyen bir hata oluştu. Diğer sayfaları menüden kullanabilirsiniz. Sorun sürerse iz numarasını sistem yöneticisine iletin.'}
        </p>
        {traceId && <p>İz no: <code>{traceId}</code></p>}
        <button type="button" className="primary" onClick={() => window.location.reload()}>
          Sayfayı yenile
        </button>
      </section>
    );
  }
}
