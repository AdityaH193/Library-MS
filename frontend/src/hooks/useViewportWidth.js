import { useEffect, useState } from 'react';

/**
 * Current viewport width, used to choose the 720p or 1080p video encode.
 *
 * Debounced through requestAnimationFrame: a resize fires continuously while a
 * window is dragged, and re-rendering five video layers on every event would
 * stutter the intro.
 */
export default function useViewportWidth() {
  const [width, setWidth] = useState(
    () => (typeof window === 'undefined' ? 1440 : window.innerWidth),
  );

  useEffect(() => {
    let frame = 0;
    const onResize = () => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(() => setWidth(window.innerWidth));
    };
    window.addEventListener('resize', onResize, { passive: true });
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener('resize', onResize);
    };
  }, []);

  return width;
}
