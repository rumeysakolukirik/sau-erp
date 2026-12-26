import { useSyncExternalStore } from 'react';
import { createPortal } from 'react-dom';
import { dismiss, toastStore } from '../utils/toast.js';
import Icon from './Icon.jsx';

/** Kısa bildirimler. Portal ile body'ye çizilir: kart veya tablo taşması bildirimi kesemez. */
export default function Toasts() {
  const items = useSyncExternalStore(toastStore.subscribe, toastStore.snapshot);
  return createPortal(
    <div className="toasts" role="status" aria-live="polite">
      {items.map((t) => (
        <div key={t.id} className="toast">
          <Icon name="check" />
          <span>{t.text}</span>
          <button type="button" className="link-button" onClick={() => dismiss(t.id)}>Kapat</button>
        </div>
      ))}
    </div>,
    document.body,
  );
}
