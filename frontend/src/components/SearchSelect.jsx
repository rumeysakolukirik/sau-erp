import { forwardRef, useEffect, useId, useImperativeHandle, useRef, useState } from 'react';
import { firstActive, moveActive } from '../utils/keyboard.js';

/**
 * Sunucuda arama yapan seçim kutusu (cari, ürün vb.).
 * search(q, signal) → Promise<item[]>, label(item) → metin. value: seçili öğe (veya null).
 *
 * Klavye: ok tuşları listede gezer, Enter seçer, Esc listeyi kapatır. Barkod okuyucu metni yazıp hemen Enter
 * gönderir; sonuç o an gelmemişse beklenir ve tek sonuç varsa kendiliğinden seçilir.
 * ref ile üst bileşen imleci bu kutuya getirebilir: ref.current.focus()
 */
const SearchSelect = forwardRef(function SearchSelect(
  { value, onChange, search, label, placeholder = 'Ara…', disabled }, ref) {
  const [text, setText] = useState('');
  const [result, setResult] = useState({ text: null, items: [] });
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  const input = useRef(null);
  const changeButton = useRef(null);
  const pickWhenLoaded = useRef(false);
  const refocus = useRef(false);
  const listId = useId();
  const items = result.items;

  // Seçim yapılınca kutunun yerini "Değiştir" düğmesi alır; ikisi de aynı ref ile odaklanır
  useImperativeHandle(ref, () => ({ focus: () => (input.current ?? changeButton.current)?.focus() }), []);

  useEffect(() => {
    if (!refocus.current) return;
    refocus.current = false;
    (input.current ?? changeButton.current)?.focus();
  }, [value]);

  const choose = (item) => {
    pickWhenLoaded.current = false;
    refocus.current = true;
    onChange(item);
    setOpen(false);
    setText('');
  };

  useEffect(() => {
    if (!open) return undefined;
    const controller = new AbortController();
    const load = (found) => {
      if (controller.signal.aborted) return;
      setResult({ text, items: found });
      setActive(firstActive(text, found.length));
      if (pickWhenLoaded.current && found.length === 1) choose(found[0]);
      pickWhenLoaded.current = false;
    };
    const timer = setTimeout(() => search(text, controller.signal).then(load).catch(() => load([])), 250);
    return () => {
      controller.abort();
      clearTimeout(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [text, open]);

  if (value) {
    return (
      <div className="selected">
        <span>{label(value)}</span>
        {!disabled && (
          <button ref={changeButton} type="button" className="link-button" onClick={() => {
            refocus.current = true;
            onChange(null);
          }}>
            Değiştir
          </button>
        )}
      </div>
    );
  }

  const onKeyDown = (e) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      setOpen(true);
      setActive(moveActive(active, e.key === 'ArrowDown' ? 1 : -1, items.length));
    } else if (e.key === 'Enter') {
      if (e.ctrlKey) return;
      e.preventDefault(); // arama kutusunda Enter formu göndermez
      if (open && result.text === text) {
        if (items[active]) choose(items[active]);
      } else if (text.trim()) {
        pickWhenLoaded.current = true;
        setOpen(true);
      }
    } else if (e.key === 'Escape') {
      setOpen(false);
    }
  };
  const listed = open && items.length > 0;

  return (
    <div className="search-select">
      <input
        ref={input}
        role="combobox"
        aria-expanded={listed}
        aria-controls={listId}
        aria-activedescendant={listed && active >= 0 ? `${listId}-${active}` : undefined}
        autoComplete="off"
        value={text}
        placeholder={placeholder}
        disabled={disabled}
        onFocus={() => setOpen(true)}
        onBlur={() => setTimeout(() => setOpen(false), 150)}
        onKeyDown={onKeyDown}
        onChange={(e) => {
          pickWhenLoaded.current = false;
          setText(e.target.value);
          setOpen(true);
        }}
      />
      {listed && (
        <ul className="options" id={listId} role="listbox">
          {items.map((item, i) => (
            <li key={item.id} id={`${listId}-${i}`} role="option" aria-selected={i === active}
              ref={i === active ? (el) => el?.scrollIntoView({ block: 'nearest' }) : undefined}>
              <button type="button" tabIndex={-1} className={i === active ? 'active' : ''}
                onMouseDown={(e) => e.preventDefault()} onClick={() => choose(item)}>
                {label(item)}
              </button>
            </li>
          ))}
        </ul>
      )}
      {open && text.trim() && result.text === text && items.length === 0 && (
        <small className="muted">Sonuç yok. Kodu, adı veya barkodu kontrol edin.</small>
      )}
    </div>
  );
});

export default SearchSelect;
