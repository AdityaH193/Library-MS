import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import CinematicScene from './CinematicScene';
import QuoteReveal from './QuoteReveal';
import AloraReveal from './AloraReveal';
import SkipIntro from './SkipIntro';
import {
  SCENES,
  REDUCED_MOTION_SCENES,
  TOTAL_DURATION_MS,
  sourcesFor,
} from './introScenes';
import useReducedMotion from '../../hooks/useReducedMotion';
import useViewportWidth from '../../hooks/useViewportWidth';

/**
 * Orchestrates the cinematic intro: advances scenes, overlaps them, manages
 * which videos exist, and hands off to authentication.
 *
 * It owns timing and lifecycle only. Individual scenes render themselves
 * (`CinematicScene`), text reveals itself (`QuoteReveal`, `AloraReveal`), and
 * the sequence itself is data (`introScenes.js`). That separation is what keeps
 * this file readable instead of one enormous component.
 *
 * ---------------------------------------------------------------------------
 * VIDEO LIFECYCLE - the part that matters for performance
 * ---------------------------------------------------------------------------
 * Five 1080p clips total about 9 MB. Mounting them all up front would queue
 * every byte against the critical path and hold five hardware decoders at once,
 * which stutters on laptops and drains phone batteries.
 *
 * Instead a sliding window of at most THREE scenes is mounted:
 *
 *      previous (exiting)   current (playing)   next (preloading)
 *
 * The previous scene stays mounted only while it is still visibly animating -
 * that overlap is what makes one shot transform into the next. The next scene
 * is mounted early and silently buffered so it never stalls on cut. Everything
 * outside that window is unmounted, and `CinematicScene`'s cleanup clears the
 * element's src so the decoder is genuinely released rather than merely paused.
 *
 * First paint therefore costs one clip - about 1 MB - not nine.
 */

/** How long before a scene ends to begin mounting and buffering the next one. */
const PRELOAD_LEAD_MS = 2600;

export default function CinematicIntro({ onComplete }) {
  const reducedMotion = useReducedMotion();
  const viewportWidth = useViewportWidth();

  // Reduced motion gets a genuinely shorter sequence, not the full one frozen.
  const scenes = reducedMotion ? REDUCED_MOTION_SCENES : SCENES;

  const [index, setIndex] = useState(0);
  const [previousIndex, setPreviousIndex] = useState(-1);
  const [preloadIndex, setPreloadIndex] = useState(-1);
  const [finished, setFinished] = useState(false);
  const [elapsed, setElapsed] = useState(0);

  // Timers are held in a ref so skipping can clear every one of them; a stray
  // timer firing after teardown would advance a sequence that no longer exists.
  const timers = useRef([]);
  const startedAt = useRef(0);

  const clearTimers = useCallback(() => {
    timers.current.forEach(clearTimeout);
    timers.current = [];
  }, []);

  const schedule = useCallback((fn, ms) => {
    const id = setTimeout(fn, ms);
    timers.current.push(id);
    return id;
  }, []);

  const totalMs = useMemo(
    () =>
      scenes.reduce(
        (sum, scene, i) =>
          sum + scene.durationMs - (i < scenes.length - 1 ? scene.overlapMs : 0),
        0,
      ),
    [scenes],
  );

  /* ---------------------------------------------------------------
     Finish / skip
     --------------------------------------------------------------- */
  const finish = useCallback(() => {
    clearTimers();
    setFinished(true);
    // A short beat so the last scene can fade rather than snap to the form.
    schedule(() => onComplete?.(), reducedMotion ? 120 : 900);
  }, [clearTimers, schedule, onComplete, reducedMotion]);

  const handleSkip = useCallback(() => {
    /*
     * Skipping must actually stop the work, not just hide it.
     *
     * Clearing the timers stops the sequence advancing, and dropping the scene
     * window to nothing unmounts every video - which triggers each scene's
     * cleanup and releases its decoder. Without this, hidden clips keep
     * downloading and decoding behind the login form, which is exactly the
     * failure the brief calls out.
     */
    clearTimers();
    setPreviousIndex(-1);
    setPreloadIndex(-1);
    setIndex(-1);
    setFinished(true);
    onComplete?.();
  }, [clearTimers, onComplete]);

  /* ---------------------------------------------------------------
     Sequence driver
     --------------------------------------------------------------- */
  useEffect(() => {
    startedAt.current = Date.now();
    let cancelled = false;

    const advance = (from) => {
      if (cancelled) return;
      const scene = scenes[from];
      if (!scene) return;

      // Mount the next scene early so it is buffered before it is needed.
      const nextIndex = from + 1;
      if (nextIndex < scenes.length) {
        const lead = Math.max(0, scene.durationMs - PRELOAD_LEAD_MS);
        schedule(() => !cancelled && setPreloadIndex(nextIndex), lead);
      }

      // Hand over at (duration - overlap), so both scenes animate together.
      const handoverAt = Math.max(
        400,
        scene.durationMs - (nextIndex < scenes.length ? scene.overlapMs : 0),
      );

      schedule(() => {
        if (cancelled) return;
        if (nextIndex >= scenes.length) {
          finish();
          return;
        }
        setPreviousIndex(from);
        setIndex(nextIndex);

        // Retire the outgoing scene once its exit animation has played out.
        // Until then it must stay mounted, or the overlap collapses into a cut.
        schedule(() => !cancelled && setPreviousIndex((p) => (p === from ? -1 : p)),
          scene.overlapMs + 800);

        advance(nextIndex);
      }, handoverAt);
    };

    advance(0);

    return () => {
      cancelled = true;
      clearTimers();
    };
    // Intentionally keyed only on the scene list: re-running this on every
    // state change would restart the sequence.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scenes]);

  /* ---------------------------------------------------------------
     Progress hairline
     --------------------------------------------------------------- */
  useEffect(() => {
    if (finished) return undefined;
    const tick = setInterval(() => {
      setElapsed(Date.now() - startedAt.current);
    }, 250);
    return () => clearInterval(tick);
  }, [finished]);

  /* ---------------------------------------------------------------
     Warm the very first clip
     ---------------------------------------------------------------
     A <link rel="preload"> in index.html would start this slightly earlier,
     but preloading video there competes with the fonts and the JS bundle. A
     fetch on mount, once the app is interactive, gets the first scene buffered
     without delaying first paint.
  */
  useEffect(() => {
    const [first] = sourcesFor(scenes[0].src, viewportWidth);
    if (!first) return;
    const link = document.createElement('link');
    link.rel = 'preload';
    link.as = 'video';
    link.href = first.src;
    document.head.appendChild(link);
    return () => link.remove();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /* ---------------------------------------------------------------
     Render: the three-scene sliding window
     --------------------------------------------------------------- */
  const windowIndices = [previousIndex, index, preloadIndex].filter(
    (i, position, all) => i >= 0 && i < scenes.length && all.indexOf(i) === position,
  );

  const currentScene = index >= 0 ? scenes[index] : null;

  return (
    <div
      className="on-dark fixed inset-0 z-50 overflow-hidden bg-ink-deep"
      style={{
        opacity: finished ? 0 : 1,
        transition: `opacity ${reducedMotion ? 150 : 900}ms cubic-bezier(0.22,1,0.36,1)`,
      }}
    >
      {/* Scene stack. Later indices paint above earlier ones so an incoming
          scene can rise over the one it replaces. */}
      {windowIndices.map((i) => {
        const scene = scenes[i];
        const phase =
          i === index ? 'active' : i === previousIndex ? 'outgoing' : 'incoming';
        return (
          <CinematicScene
            key={`${scene.id}-${i}`}
            scene={scene}
            phase={phase}
            zIndex={i === index ? 10 : i === previousIndex ? 5 : 1}
            viewportWidth={viewportWidth}
            reducedMotion={reducedMotion}
            // A scene mounted only to buffer must not play yet.
            paused={phase === 'incoming'}
          />
        );
      })}

      {/* Quote for the active scene. Keyed by scene id so the animation
          restarts cleanly rather than reusing the previous scene's state. */}
      {currentScene?.quote && (
        <QuoteReveal
          key={`quote-${currentScene.id}`}
          text={currentScene.quote.text}
          attribution={currentScene.quote.attribution}
          appearAtMs={currentScene.quote.appearAtMs}
          holdMs={currentScene.quote.holdMs}
          reducedMotion={reducedMotion}
        />
      )}

      {/* Brand reveal rides the final scene rather than occupying a black
          screen of its own, which keeps the handoff to the form continuous. */}
      {currentScene?.reveal && (
        <AloraReveal
          key={`reveal-${currentScene.id}`}
          appearAtMs={currentScene.reveal.appearAtMs}
          reducedMotion={reducedMotion}
        />
      )}

      {/* Grain. A very low-opacity noise layer over everything, which stops
          the large flat dark areas from showing gradient banding on 8-bit
          displays - the kind of artefact that makes dark UI look cheap. */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 z-[35] opacity-[0.035] mix-blend-overlay"
        style={{
          backgroundImage:
            "url(\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='140' height='140'%3E%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='0.85' numOctaves='3'/%3E%3C/filter%3E%3Crect width='140' height='140' filter='url(%23n)'/%3E%3C/svg%3E\")",
        }}
      />

      {!finished && (
        <SkipIntro
          onSkip={handleSkip}
          progress={totalMs > 0 ? elapsed / totalMs : 0}
          reducedMotion={reducedMotion}
        />
      )}

      {/* The intro is decorative. Screen readers get one clear statement and
          the skip button; they are not read a scene-by-scene description. */}
      <span className="sr-only">
        ALORA introduction. Press Escape or use the skip intro button to go
        straight to sign in.
      </span>
    </div>
  );
}
