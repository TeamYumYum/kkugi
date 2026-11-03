import { useState, useSyncExternalStore } from 'react';

const query = '(prefers-reduced-motion: reduce)';
const reducedMotion = () => window.matchMedia?.(query).matches ?? true;
const pageVisible = () => document.visibilityState !== 'hidden';
function subscribeMotion(update: () => void) {
  const media = window.matchMedia?.(query);
  media?.addEventListener('change', update);
  return () => media?.removeEventListener('change', update);
}
function subscribeVisibility(update: () => void) {
  document.addEventListener('visibilitychange', update);
  return () => document.removeEventListener('visibilitychange', update);
}

export function useAmbientMotion() {
  const reduced = useSyncExternalStore(subscribeMotion, reducedMotion, () => true);
  const visible = useSyncExternalStore(subscribeVisibility, pageVisible, () => false);
  const [paused, setPaused] = useState(false);
  return { moving: !reduced && !paused && visible, reduced, paused, setPaused };
}
