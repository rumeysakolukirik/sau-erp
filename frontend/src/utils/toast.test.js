import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { dismiss, toast, toastStore } from './toast.js';

const texts = () => toastStore.snapshot().map((t) => t.text);

describe('kısa bildirim', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    vi.runAllTimers();
    vi.useRealTimers();
  });

  it('beş saniye sonra kendiliğinden kalkar', () => {
    toast('Kaydedildi');
    vi.advanceTimersByTime(4999);
    expect(texts()).toEqual(['Kaydedildi']);
    vi.advanceTimersByTime(1);
    expect(texts()).toEqual([]);
  });

  it('en çok üç bildirim durur, en eskisi düşer', () => {
    ['1', '2', '3', '4'].forEach(toast);
    expect(texts()).toEqual(['2', '3', '4']);
  });

  it('kapatılan bildirim kalkar ve ekrana haber verilir', () => {
    const listener = vi.fn();
    const stop = toastStore.subscribe(listener);
    const id = toast('Kaydedildi');
    dismiss(id);
    expect(texts()).toEqual([]);
    expect(listener).toHaveBeenCalledTimes(2);
    stop();
  });
});
