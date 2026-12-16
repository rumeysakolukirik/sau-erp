import { useCallback, useEffect, useRef, useState } from 'react';
import { computeWindow } from '../utils/virtualWindow.js';

/**
 * Uzun tablolar için sanallaştırma. Satır sayısı eşiğin altındaysa hepsi çizilir (sanallaştırma kapalı).
 * Kullanım: <div {...scrollProps}><table>…<tbody>{pad('top')}{rows.slice(start, end).map(…)}{pad('bottom')}</tbody></table></div>
 */
export function useVirtualRows(count, { rowHeight = 36, height = 560, threshold = 150, overscan = 10 } = {}) {
  const ref = useRef(null);
  const [scrollTop, setScrollTop] = useState(0);
  const enabled = count > threshold;

  useEffect(() => {
    if (ref.current) ref.current.scrollTop = 0;
    setScrollTop(0);
  }, [count]);

  const onScroll = useCallback((e) => {
    const top = e.currentTarget.scrollTop;
    window.requestAnimationFrame(() => setScrollTop(top));
  }, []);

  if (!enabled) {
    return { enabled, start: 0, end: count, scrollProps: {}, pad: () => null };
  }
  const w = computeWindow({ count, rowHeight, scrollTop, viewportHeight: height, overscan });
  const pad = (where, colSpan = 20) => {
    const h = where === 'top' ? w.padTop : w.padBottom;
    return h > 0 ? <tr aria-hidden="true" style={{ height: h }}><td colSpan={colSpan} style={{ padding: 0, border: 0 }} /></tr> : null;
  };
  return {
    enabled,
    start: w.start,
    end: w.end,
    pad,
    scrollProps: { ref, onScroll, className: 'virtual-scroll', style: { maxHeight: height } },
  };
}
