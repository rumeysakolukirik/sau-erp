export default function Pager({ page, totalPages, totalItems, onChange }) {
  if (!totalItems) return null;
  return (
    <div className="pager">
      <button type="button" disabled={page <= 0} onClick={() => onChange(page - 1)}>
        ‹ Önceki
      </button>
      <span className="muted">
        Sayfa {page + 1} / {Math.max(totalPages, 1)} · {totalItems} kayıt
      </span>
      <button type="button" disabled={page + 1 >= totalPages} onClick={() => onChange(page + 1)}>
        Sonraki ›
      </button>
    </div>
  );
}
