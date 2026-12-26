import { useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import { api } from '../api/client.js';
import { useAuth } from '../context/AuthContext.jsx';
import { formatAmount } from '../utils/format.js';
import { moveActive } from '../utils/keyboard.js';
import { findScreens, recordSources } from '../utils/palette.js';
import Icon from './Icon.jsx';

const LIMIT = 5;
const SEARCH = {
  '/cari': (q, signal) => api.get('/parties', { q, active: true, size: LIMIT }, { signal }).then((r) => r.items.map((p) => ({
    key: `p${p.id}`, to: `/cari/${p.id}`, icon: 'users', label: p.displayName, hint: `Cari · ${p.code}`,
  }))),
  '/stok/urunler': (q, signal) => api.get('/products', { q, active: true, size: LIMIT }, { signal }).then((r) => r.items.map((p) => ({
    key: `u${p.id}`, to: `/stok/urunler/${p.id}`, icon: 'box', label: p.name, hint: `Ürün · ${p.code}`,
  }))),
  '/faturalar': (q, signal) => api.get('/invoices', { q, size: LIMIT }, { signal }).then((r) => r.items.map((i) => ({
    key: `f${i.id}`, to: `/faturalar/${i.id}`, icon: 'invoice', label: `${i.invoiceNo ?? 'Taslak'} · ${i.partyName}`,
    hint: `Fatura · ${formatAmount(i.payableAmount, i.currencyCode)}`,
  }))),
};

/** Ctrl+K: ekran, cari, ürün ve faturayı tek kutudan bulur. Ok tuşlarıyla gezilir, Enter açar, Esc kapatır. */
export default function CommandPalette({ groups, onClose }) {
  const { hasRole } = useAuth();
  const navigate = useNavigate();
  const [text, setText] = useState('');
  const [records, setRecords] = useState({ text: '', items: [], failed: false });
  const [active, setActive] = useState(0);
  const input = useRef(null);

  // Kapanınca imleç, palet açılmadan önceki yerine döner
  useEffect(() => {
    const before = document.activeElement;
    input.current?.focus();
    return () => before?.focus?.();
  }, []);

  useEffect(() => {
    const sources = recordSources(groups, text);
    if (sources.length === 0) {
      setRecords({ text, items: [], failed: false });
      return undefined;
    }
    const controller = new AbortController();
    const timer = setTimeout(async () => {
      const found = await Promise.allSettled(sources.map((to) => SEARCH[to](text.trim(), controller.signal)));
      if (controller.signal.aborted) return;
      setRecords({
        text,
        items: found.flatMap((r) => (r.status === 'fulfilled' ? r.value : [])),
        failed: found.some((r) => r.status === 'rejected'),
      });
    }, 200);
    return () => {
      controller.abort();
      clearTimeout(timer);
    };
    // groups yalnızca oturumla değişir
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [text]);

  const screens = useMemo(() => findScreens(groups, hasRole, text), [groups, hasRole, text]);
  const searching = records.text !== text;
  const items = searching ? screens : [...screens, ...records.items];

  const open = (item) => {
    onClose();
    navigate(item.to);
  };

  const onKeyDown = (e) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      setActive(moveActive(active, e.key === 'ArrowDown' ? 1 : -1, items.length));
    } else if (e.key === 'Enter') {
      e.preventDefault();
      if (items[active]) open(items[active]);
    } else if (e.key === 'Escape') {
      onClose();
    } else if (e.key === 'Tab') {
      e.preventDefault(); // imleç pencerenin arkasındaki sayfaya kaçmasın
    }
  };

  return createPortal(
    <div className="palette-back" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className="palette" role="dialog" aria-modal="true" aria-label="Hızlı arama">
        <input
          ref={input}
          role="combobox"
          aria-label="Ekran, cari, ürün veya fatura ara"
          aria-expanded="true"
          aria-controls="palette-list"
          aria-activedescendant={items[active] ? `palette-${active}` : undefined}
          autoComplete="off"
          placeholder="Ekran, cari, ürün veya fatura ara…"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setActive(0);
          }}
          onKeyDown={onKeyDown}
        />
        <ul id="palette-list" role="listbox" aria-label="Sonuçlar">
          {items.map((item, i) => (
            <li key={item.key} id={`palette-${i}`} role="option" aria-selected={i === active}
              ref={i === active ? (el) => el?.scrollIntoView({ block: 'nearest' }) : undefined}>
              <button type="button" tabIndex={-1} className={i === active ? 'active' : ''}
                onMouseDown={(e) => e.preventDefault()} onClick={() => open(item)}>
                <Icon name={item.icon} />
                <span>{item.label}</span>
                <small>{item.hint}</small>
              </button>
            </li>
          ))}
        </ul>
        {searching && <p className="muted" role="status">Kayıtlar aranıyor…</p>}
        {!searching && records.failed && <p className="muted" role="status">Kayıtların bir kısmı aranamadı. Biraz sonra yeniden deneyin.</p>}
        {!searching && !records.failed && items.length === 0 && (
          <p className="muted" role="status">Sonuç yok. Ekran adını, cari unvanını, ürün kodunu veya fatura numarasını deneyin.</p>
        )}
      </div>
    </div>,
    document.body,
  );
}
