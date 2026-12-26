/** Sayfa paketi indirilemedi mi? Metin tarayıcıya göre değişir (Chrome, Firefox, Safari). */
export const isChunkError = (error) =>
  /dynamically imported module|importing a module script failed|unable to preload css/i.test(String(error?.message ?? error));
