import { useEffect, useRef, useState } from 'react';

/**
 * Sunucuda arama yapan seçim kutusu (cari, ürün vb.).
 * search(q) → Promise<item[]>, label(item) → metin. value: seçili öğe (veya null).
 */
export default function SearchSelect({ value, onChange, search, label, placeholder = 'Ara…', disabled }) {
  const [text, setText] = useState('');
  const [items, setItems] = useState([]);
  const [open, setOpen] = useState(false);
  const timer = useRef(null);

  useEffect(() => {
    if (!open) return undefined;
    clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      search(text).then(setItems).catch(() => setItems([]));
    }, 250);
    return () => clearTimeout(timer.current);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [text, open]);

  if (value) {
    return (
      <div className="selected">
        <span>{label(value)}</span>
        {!disabled && (
          <button type="button" className="link-button" onClick={() => onChange(null)}>
            Değiştir
          </button>
        )}
      </div>
    );
  }
  return (
    <div className="search-select">
      <input
        value={text}
        placeholder={placeholder}
        disabled={disabled}
        onFocus={() => setOpen(true)}
        onBlur={() => setTimeout(() => setOpen(false), 150)}
        onChange={(e) => setText(e.target.value)}
      />
      {open && items.length > 0 && (
        <ul className="options">
          {items.map((item) => (
            <li key={item.id}>
              <button
                type="button"
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => {
                  onChange(item);
                  setOpen(false);
                  setText('');
                }}
              >
                {label(item)}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
