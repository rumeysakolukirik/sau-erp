/** Veri gelene kadar sayfanın yerini tutan gri çizgiler. Ekran okuyucu "Yükleniyor…" duyar. */
export default function Skeleton({ rows = 5, title = false }) {
  return (
    <div className="skeleton" role="status">
      <span className="sr-only">Yükleniyor…</span>
      {title && <span className="skeleton-bar skeleton-title" />}
      {Array.from({ length: rows }, (_, i) => <span key={i} className="skeleton-bar" />)}
    </div>
  );
}
