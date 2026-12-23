// Kısa bildirim kuyruğu. Sayfa değişse de bildirim kalır, bu yüzden bileşen durumunda değil burada tutulur.
const VISIBLE_MS = 5000;
const MAX = 3;

let items = [];
let nextId = 1;
const listeners = new Set();

function change(next) {
  items = next;
  listeners.forEach((listener) => listener());
}

export function dismiss(id) {
  if (items.some((t) => t.id === id)) change(items.filter((t) => t.id !== id));
}

/** Biten işi haber verir. Hatalar burada değil, ilgili formun yanında kalıcı olarak gösterilir. */
export function toast(text) {
  const id = nextId++;
  change([...items, { id, text }].slice(-MAX));
  setTimeout(() => dismiss(id), VISIBLE_MS);
  return id;
}

export const toastStore = {
  subscribe(listener) {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
  snapshot: () => items,
};
