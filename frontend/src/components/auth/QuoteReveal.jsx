import { useEffect, useState } from 'react';

/**
 * A literary quote, composited into a cinematic scene.
 *
 * The brief's requirement was that this must not look like an HTML heading
 * dropped on a video. Four things achieve that:
 *
 *  1. WORDS ANIMATE INDEPENDENTLY. Each word rises on its own short delay, so
 *     the line assembles rather than appearing. A single block fading in is the
 *     giveaway of text-over-video.
 *  2. IT FOCUSES, NOT JUST FADES. Each word starts blurred and slightly below
 *     its final position, so it resolves out of the footage like a rack focus.
 *  3. THE SCRIM IS SHAPED, NOT FLAT. A radial gradient darkens only the middle
 *     of the frame where the words sit, leaving the footage clean at the edges.
 *     A uniform overlay would flatten the whole image and read as a UI panel.
 *  4. IT LEAVES BY MOVING ON. The line drifts upward and defocuses on exit,
 *     continuing the camera's motion instead of snapping off.
 *
 * Reduced motion collapses all of this to one short opacity change.
 */
export default function QuoteReveal({
  text,
  attribution,
  appearAtMs = 1200,
  holdMs = 4000,
  reducedMotion = false,
}) {
  // 'waiting' -> 'entering' -> 'leaving'
  const [stage, setStage] = useState('waiting');

  useEffect(() => {
    const enterAt = reducedMotion ? Math.min(appearAtMs, 400) : appearAtMs;
    const leaveAt = enterAt + (reducedMotion ? Math.min(holdMs, 1800) : holdMs);

    const enterTimer = setTimeout(() => setStage('entering'), enterAt);
    const leaveTimer = setTimeout(() => setStage('leaving'), leaveAt);

    return () => {
      clearTimeout(enterTimer);
      clearTimeout(leaveTimer);
    };
  }, [appearAtMs, holdMs, reducedMotion]);

  const words = text.split(' ');
  const visible = stage === 'entering';
  const leaving = stage === 'leaving';

  return (
    <div className="pointer-events-none absolute inset-0 z-20 flex items-center justify-center">
      {/* Shaped scrim: darkens only behind the words. Fades in with the quote
          so the frame is never needlessly dimmed. */}
      <div
        className="text-scrim"
        style={{
          opacity: visible ? 1 : 0,
          transition: 'opacity 1600ms cubic-bezier(0.22,1,0.36,1)',
        }}
      />

      <figure className="relative mx-auto max-w-[min(52rem,88vw)] px-6 text-center">
        <blockquote>
          <p
            className="quote-line text-[clamp(1.5rem,4.6vw,3.4rem)]"
            style={{
              opacity: leaving && reducedMotion ? 0 : 1,
              transition: 'opacity 900ms linear',
            }}
          >
            {words.map((word, index) => (
              <span
                key={`${word}-${index}`}
                className="inline-block"
                style={{
                  // Per-word state. The staggered delay is what makes the line
                  // assemble; 90ms is slow enough to read as deliberate and
                  // fast enough that the sentence still lands as one thought.
                  opacity: visible ? 1 : 0,
                  transform: reducedMotion
                    ? 'none'
                    : visible
                      ? 'translateY(0) scale(1)'
                      : leaving
                        ? 'translateY(-16px) scale(0.99)'
                        : 'translateY(20px) scale(1.01)',
                  filter: reducedMotion ? 'none' : visible ? 'blur(0)' : 'blur(9px)',
                  transition: reducedMotion
                    ? 'opacity 400ms linear'
                    : `opacity 1500ms cubic-bezier(0.22,1,0.36,1) ${index * 90}ms, ` +
                      `transform 1700ms cubic-bezier(0.22,1,0.36,1) ${index * 90}ms, ` +
                      `filter 1500ms cubic-bezier(0.22,1,0.36,1) ${index * 90}ms`,
                  // A trailing space that survives inline-block layout.
                  marginRight: '0.28em',
                }}
              >
                {word}
              </span>
            ))}
          </p>
        </blockquote>

        {attribution && (
          <figcaption
            className="mt-7 flex items-center justify-center gap-4"
            style={{
              opacity: visible ? 1 : 0,
              transform: reducedMotion
                ? 'none'
                : visible
                  ? 'translateY(0)'
                  : 'translateY(12px)',
              // Attribution waits for the last word, so it reads as a credit
              // rather than part of the sentence.
              transition:
                `opacity 1400ms cubic-bezier(0.22,1,0.36,1) ${words.length * 90 + 350}ms, ` +
                `transform 1400ms cubic-bezier(0.22,1,0.36,1) ${words.length * 90 + 350}ms`,
            }}
          >
            {/* A short brown rule instead of an em dash: the accent colour
                appears as a mark of light, consistent with the candle. */}
            <span className="h-px w-10 bg-gradient-to-r from-transparent to-walnut-light" />
            <cite className="eyebrow not-italic text-walnut-cream">{attribution}</cite>
            <span className="h-px w-10 bg-gradient-to-l from-transparent to-walnut-light" />
          </figcaption>
        )}
      </figure>
    </div>
  );
}
