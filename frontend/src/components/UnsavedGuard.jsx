import { useEffect, useRef } from 'react';
import { useBlocker } from 'react-router-dom';

/**
 * Kaydedilmemiş değişiklik varken sayfadan çıkışı durdurur ve sorar. allowed.current true ise (kayıt başarılı) sormaz.
 * Uygulama içi geçişte kendi penceremiz, sekme kapanırken tarayıcının kendi uyarısı çıkar.
 */
export default function UnsavedGuard({ dirty, allowed }) {
  const dialog = useRef(null);
  const blocker = useBlocker(({ currentLocation, nextLocation }) => dirty && !allowed.current
    && currentLocation.pathname !== nextLocation.pathname);
  const blocked = blocker.state === 'blocked';

  useEffect(() => {
    if (!dirty) return undefined;
    const warn = (e) => {
      if (!allowed.current) e.preventDefault();
    };
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty, allowed]);

  useEffect(() => {
    if (blocked) dialog.current?.showModal();
    else dialog.current?.close();
  }, [blocked]);

  return (
    <dialog ref={dialog} className="card confirm" aria-labelledby="unsaved-title"
      onCancel={(e) => { e.preventDefault(); blocker.reset?.(); }}>
      <h2 id="unsaved-title">Kaydedilmemiş değişiklikler var</h2>
      <p>Bu sayfadan çıkarsanız yazdıklarınız silinir.</p>
      <div className="actions">
        <button type="button" onClick={() => blocker.proceed?.()}>Kaydetmeden çık</button>
        <button type="button" className="primary" autoFocus onClick={() => blocker.reset?.()}>Sayfada kal</button>
      </div>
    </dialog>
  );
}
