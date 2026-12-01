import { useEffect, useState } from 'react';

/**
 * Tracks the `prefers-reduced-motion` media query, reactively.
 *
 * Read once at mount would be enough for most pages, but the intro is long
 * enough that a viewer could change the OS setting while it plays - and a
 * listener costs nothing.
 *
 * Defaults to `false` so the cinematic path is the norm; the check runs before
 * paint via useEffect, and the intro reads it before starting its timers.
 */
export default function useReducedMotion() {
  const [prefersReduced, setPrefersReduced] = useState(
    () =>
      typeof window !== 'undefined' &&
      window.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true,
  );

  useEffect(() => {
    const query = window.matchMedia('(prefers-reduced-motion: reduce)');
    const update = (event) => setPrefersReduced(event.matches);
    query.addEventListener('change', update);
    return () => query.removeEventListener('change', update);
  }, []);

  return prefersReduced;
}
