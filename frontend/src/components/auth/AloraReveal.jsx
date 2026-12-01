import { useEffect, useState } from 'react';

/**
 * The ALORA wordmark reveal.
 *
 * The brief asked for elegant and restrained, and explicitly not a cheesy logo
 * animation. So there is no spin, no bounce, no shine sweep. Exactly one idea
 * carries it: the letters begin too widely tracked and slightly out of focus,
 * then SETTLE inward into their final spacing as they sharpen.
 *
 * Letter-spacing is an unusual property to animate and that is precisely why it
 * works here - it reads as type being set rather than as an element appearing,
 * which suits a product about books. It is also cheap: no layout thrash beyond
 * one text node.
 *
 * Sequence: rule -> wordmark -> rule -> tagline, each waiting on the last, so
 * the composition assembles top to bottom instead of arriving at once.
 */
export default function AloraReveal({ appearAtMs = 1800, reducedMotion = false, onRevealed }) {
  const [shown, setShown] = useState(false);

  useEffect(() => {
    const delay = reducedMotion ? Math.min(appearAtMs, 500) : appearAtMs;
    const timer = setTimeout(() => {
      setShown(true);
      onRevealed?.();
    }, delay);
    return () => clearTimeout(timer);
  }, [appearAtMs, reducedMotion, onRevealed]);

  // Stagger offsets, in ms, from the moment the reveal begins.
  const T = reducedMotion
    ? { rule: 0, mark: 0, tagline: 120 }
    : { rule: 0, mark: 250, tagline: 1500 };

  const ease = 'cubic-bezier(0.22,1,0.36,1)';

  return (
    <div className="pointer-events-none absolute inset-0 z-30 flex items-center justify-center">
      {/*
        A soft walnut-brown pool behind the wordmark. This is the only place the
        accent appears as light rather than as ink, and it ties the reveal back
        to the candle flame that opened the sequence.
      */}
      <div
        className="absolute h-[36rem] w-[36rem] max-w-[92vw] rounded-full blur-3xl"
        style={{
          background:
            'radial-gradient(circle, rgba(92,64,51,0.26), rgba(43,30,23,0.12) 45%, transparent 70%)',
          opacity: shown ? 1 : 0,
          transform: reducedMotion ? 'none' : `scale(${shown ? 1 : 0.7})`,
          transition: `opacity 2600ms ${ease}, transform 3200ms ${ease}`,
        }}
      />

      <div className="relative flex flex-col items-center px-6">
        {/* Upper rule: a thin line of light that widens outward. */}
        <span
          className="mb-8 h-px bg-gradient-to-r from-transparent via-walnut-light to-transparent"
          style={{
            width: shown ? 'min(15rem, 55vw)' : '0rem',
            opacity: shown ? 1 : 0,
            transition: `width 2200ms ${ease} ${T.rule}ms, opacity 1200ms linear ${T.rule}ms`,
          }}
        />

        {/* The wordmark. letter-spacing animates from 0.7em to the brand 0.42em. */}
        <h1
          className="brand-mark text-center text-[clamp(2.6rem,11vw,7.5rem)] leading-none text-parchment"
          style={{
            opacity: shown ? 1 : 0,
            letterSpacing: shown ? '0.42em' : '0.78em',
            filter: reducedMotion ? 'none' : shown ? 'blur(0)' : 'blur(14px)',
            // The wordmark is tracked right, so it needs a compensating indent
            // to sit optically centred - without this it reads left-heavy.
            textIndent: '0.42em',
            transition: reducedMotion
              ? `opacity 500ms linear ${T.mark}ms`
              : `opacity 2000ms ${ease} ${T.mark}ms, ` +
                `letter-spacing 2800ms ${ease} ${T.mark}ms, ` +
                `filter 2200ms ${ease} ${T.mark}ms`,
          }}
        >
          ALORA
        </h1>

        {/* Lower rule, mirroring the upper one. */}
        <span
          className="mt-8 h-px bg-gradient-to-r from-transparent via-walnut-light to-transparent"
          style={{
            width: shown ? 'min(11rem, 40vw)' : '0rem',
            opacity: shown ? 0.8 : 0,
            transition: `width 2400ms ${ease} ${T.mark + 500}ms, opacity 1400ms linear ${T.mark + 500}ms`,
          }}
        />

        {/*
          Tagline. Arrives well after the wordmark has settled so the two are
          read in sequence, and rendered in the sans face - the serif belongs to
          the brand itself, the sans to everything that explains it.
        */}
        <p
          className="mt-7 text-center font-sans text-[clamp(0.72rem,1.6vw,0.95rem)]
                     font-light uppercase text-mist"
          style={{
            letterSpacing: '0.34em',
            textIndent: '0.34em',
            opacity: shown ? 1 : 0,
            transform: reducedMotion ? 'none' : `translateY(${shown ? 0 : 10}px)`,
            transition: `opacity 1800ms ${ease} ${T.tagline}ms, transform 1800ms ${ease} ${T.tagline}ms`,
          }}
        >
          Discover. Borrow. Explore.
        </p>
      </div>
    </div>
  );
}
