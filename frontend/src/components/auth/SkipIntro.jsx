import { useEffect, useState } from 'react';

/**
 * The skip control, plus a progress hairline for the whole intro.
 *
 * Three deliberate choices:
 *
 *  - It FADES IN after a moment rather than being present from frame one.
 *    Appearing instantly undercuts the opening shot; appearing too late traps
 *    the viewer. About a second and a half is enough to establish the scene
 *    while still being there before anyone reaches for it.
 *  - It is a real <button>, reachable by keyboard and announced to screen
 *    readers. The intro is decorative, so skipping it must not require sight.
 *  - It reports progress. A viewer who does not know how long a cinematic intro
 *    runs is far more likely to skip it, so the hairline is there to reassure
 *    rather than to decorate.
 *
 * Escape also skips, which is the convention people try first.
 */
export default function SkipIntro({ onSkip, progress = 0, reducedMotion = false }) {
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    const timer = setTimeout(() => setVisible(true), reducedMotion ? 200 : 1500);
    return () => clearTimeout(timer);
  }, [reducedMotion]);

  useEffect(() => {
    const onKeyDown = (event) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        onSkip();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [onSkip]);

  return (
    <>
      {/* Progress hairline, pinned to the top edge. Brown, 1px, no chrome. */}
      <div
        className="pointer-events-none fixed inset-x-0 top-0 z-40 h-px bg-parchment/5"
        style={{ opacity: visible ? 1 : 0, transition: 'opacity 900ms linear' }}
      >
        <div
          className="h-full bg-gradient-to-r from-walnut-deep via-walnut to-walnut-light"
          style={{
            width: `${Math.min(100, Math.max(0, progress * 100))}%`,
            // Linear, not eased: a progress bar that eases is lying about time.
            transition: 'width 240ms linear',
          }}
        />
      </div>

      <button
        type="button"
        onClick={onSkip}
        className="group fixed bottom-7 right-7 z-40 flex items-center gap-2.5
                   rounded-full border border-parchment/12 bg-ink-deep/45 px-5 py-2.5
                   font-sans text-xs font-medium uppercase text-mist backdrop-blur-md
                   transition-all duration-400 ease-cinematic
                   hover:border-walnut-light/60 hover:bg-ink-deep/70 hover:text-parchment
                   focus-visible:text-parchment
                   sm:bottom-9 sm:right-9"
        style={{
          letterSpacing: '0.16em',
          opacity: visible ? 1 : 0,
          transform: visible ? 'translateY(0)' : 'translateY(10px)',
          transition:
            'opacity 1100ms cubic-bezier(0.22,1,0.36,1), ' +
            'transform 1100ms cubic-bezier(0.22,1,0.36,1), ' +
            'color 400ms, border-color 400ms, background-color 400ms',
        }}
      >
        Skip intro
        {/* The arrow nudges right on hover - a small, quiet affordance. */}
        <span
          aria-hidden="true"
          className="transition-transform duration-400 ease-cinematic group-hover:translate-x-1"
        >
          &rarr;
        </span>
      </button>
    </>
  );
}
