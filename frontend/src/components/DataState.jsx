import Skeleton from './Skeleton.jsx';

/** Yükleniyor / hata durumlarını tek yerde gösterir. */
export default function DataState({ loading, error, children }) {
  if (loading) return <Skeleton />;
  if (error) {
    return (
      <div className="alert">
        {error.message}
        {(error.traceId || error.requestId) && (
          <small title="Destek için: OpenSearch Dashboards'ta trace.id ile aranabilir">
            {' '}(İz no: {error.traceId ?? error.requestId})
          </small>
        )}
      </div>
    );
  }
  return children;
}
