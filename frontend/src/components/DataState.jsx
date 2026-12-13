/** Yükleniyor / hata durumlarını tek yerde gösterir. */
export default function DataState({ loading, error, children }) {
  if (loading) return <p className="muted">Yükleniyor…</p>;
  if (error) {
    return (
      <div className="alert">
        {error.message}
        {error.requestId && <small> (İstek no: {error.requestId})</small>}
      </div>
    );
  }
  return children;
}
