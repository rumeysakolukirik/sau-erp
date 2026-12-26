import { useCallback, useState } from 'react';

const KEY = 'erp-theme';

/** Açık/koyu tema. Tercih tarayıcıda saklanır; ilk çizimden önce public/theme.js uygular. */
export function useTheme() {
  const [theme, setTheme] = useState(() => (document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light'));

  const toggle = useCallback(() => {
    const next = theme === 'dark' ? 'light' : 'dark';
    if (next === 'dark') document.documentElement.dataset.theme = 'dark';
    else delete document.documentElement.dataset.theme;
    try {
      localStorage.setItem(KEY, next);
    } catch {
      // depolama kapalıysa tercih yalnızca bu sekmede geçerli olur
    }
    setTheme(next);
  }, [theme]);

  return { theme, toggle };
}
