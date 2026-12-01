import { useEffect, useRef } from 'react';
import { TRANSITION, sourcesFor } from './introScenes';

/**
 * One scene of the cinematic intro: a video layer plus its grade and motion.
 *
 * Renders a single scene and nothing else. It knows how to play a clip and how
 * to apply a transition treatment; it knows nothing about the sequence, which
 * is `CinematicIntro`'s job.
 *
 * ---------------------------------------------------------------------------
 * HOW THE TRANSITIONS WORK
 * ---------------------------------------------------------------------------
 * Every scene is absolutely positioned in the same stacking context, and
 * neighbouring scenes are on screen SIMULTANEOUSLY during the overlap window.
 * A scene is always in one of three phases:
 *
 *   incoming - mounted, playing, mid-way through its enter treatment
 *   active   - fully visible, drifting slowly under its own camera move
 *   outgoing - still visible and still moving while the next scene enters
 *
 * Because the outgoing scene keeps animating underneath the incoming one, the
 * viewer reads it as one continuous camera move rather than two clips swapped.
 * That overlap is the whole difference between this and a slideshow.
 *
 * Each treatment combines several properties - scale, translate, blur and
 * clip-path - because a single property is what makes a transition look cheap.
 */

/**
 * Transition treatments.
 *
 * `from` is where an incoming scene starts, `to` is where an outgoing scene
 * ends. The active state is always neutral, so a scene at rest is undistorted
 * and the footage is seen clean.
 */
const TREATMENTS = {
  [TRANSITION.EMERGE]: {
    // Opens from darkness, slightly enlarged and soft, as if the eye is
    // adjusting to a dim room.
    from: { opacity: 0, scale: 1.1, blur: 14, y: 0, clip: 'inset(0% 0% 0% 0%)' },
    to: { opacity: 0, scale: 1.05, blur: 10, y: 0, clip: 'inset(0% 0% 0% 0%)' },
  },

  [TRANSITION.PUSH_THROUGH]: {
    // The camera keeps travelling forward past the subject: the outgoing scene
    // scales up and softens as though it passed the focal plane, while the
    // incoming one arrives slightly small and sharpens. This is what creates
    // the feeling of moving deeper into the library.
    from: { opacity: 0, scale: 0.92, blur: 10, y: 0, clip: 'inset(0% 0% 0% 0%)' },
    to: { opacity: 0, scale: 1.28, blur: 18, y: 0, clip: 'inset(0% 0% 0% 0%)' },
  },

  [TRANSITION.BOOK_OPEN]: {
    // A vertical iris: the frame opens from a horizontal band outward, the way
    // a book cover lifts to reveal the page beneath. clip-path does the work,
    // which is far more dimensional than a fade.
    from: {
      opacity: 0.15,
      scale: 1.14,
      blur: 6,
      y: 0,
      clip: 'inset(46% 0% 46% 0%)',
    },
    to: {
      opacity: 0,
      scale: 1.05,
      blur: 12,
      y: 0,
      clip: 'inset(0% 0% 0% 0%)',
    },
  },

  [TRANSITION.DRIFT]: {
    // Lateral parallax. The incoming scene slides in from a small offset while
    // the outgoing one continues past, so the two move together like layers at
    // different depths.
    from: { opacity: 0, scale: 1.12, blur: 8, y: 0, x: 4, clip: 'inset(0% 0% 0% 0%)' },
    to: { opacity: 0, scale: 1.06, blur: 10, y: 0, x: -4, clip: 'inset(0% 0% 0% 0%)' },
  },

  [TRANSITION.RECEDE]: {
    // Everything pulls back and darkens - the approach to the ALORA reveal.
    from: { opacity: 0, scale: 1.2, blur: 16, y: 0, clip: 'inset(0% 0% 0% 0%)' },
    to: { opacity: 0, scale: 0.94, blur: 14, y: 0, clip: 'inset(0% 0% 0% 0%)' },
  },

  [TRANSITION.DIM]: {
    // Light simply drains out. Used for the reduced-motion path and the final
    // handoff to the auth form, where movement would fight the form appearing.
    from: { opacity: 0, scale: 1.02, blur: 4, y: 0, clip: 'inset(0% 0% 0% 0%)' },
    to: { opacity: 0, scale: 1, blur: 6, y: 0, clip: 'inset(0% 0% 0% 0%)' },
  },
};

/** Neutral resting state: undistorted, so the footage is seen clean. */
const AT_REST = { opacity: 1, scale: 1, blur: 0, y: 0, x: 0, clip: 'inset(0% 0% 0% 0%)' };

function toStyle(state, scaleMultiplier = 1, transitionMs = 1800, reducedMotion = false) {
  const { opacity, scale, blur, y, x, clip } = { ...AT_REST, ...state };

  if (reducedMotion) {
    // Opacity only: no transform, no blur, no clip animation.
    return {
      opacity,
      transition: `opacity ${Math.min(transitionMs, 600)}ms linear`,
    };
  }

  return {
    opacity,
    transform:
      `scale(${(scale * scaleMultiplier).toFixed(4)}) ` +
      `translate3d(${x || 0}%, ${y || 0}%, 0)`,
    filter: blur > 0 ? `blur(${blur}px)` : 'none',
    clipPath: clip,
    // A single long transition across all four properties, on a curve that
    // starts and ends slowly. Matching durations is what makes the combined
    // move read as one gesture instead of four animations.
    transition:
      `opacity ${transitionMs}ms cubic-bezier(0.22,1,0.36,1), ` +
      `transform ${transitionMs}ms cubic-bezier(0.22,1,0.36,1), ` +
      `filter ${transitionMs}ms cubic-bezier(0.22,1,0.36,1), ` +
      `clip-path ${transitionMs}ms cubic-bezier(0.22,1,0.36,1)`,
  };
}

/**
 * @param {object}  scene          entry from introScenes.SCENES
 * @param {string}  phase          'incoming' | 'active' | 'outgoing'
 * @param {number}  viewportWidth  used to pick the 720p or 1080p encode
 * @param {boolean} reducedMotion  strips transforms, blur and clip animation
 * @param {boolean} paused         holds playback (used while skipping)
 * @param {number}  zIndex         later scenes stack above earlier ones
 * @param {Function} onReady       fired once the clip can actually play
 */
export default function CinematicScene({
  scene,
  phase,
  viewportWidth,
  reducedMotion = false,
  paused = false,
  zIndex = 0,
  onReady,
}) {
  const videoRef = useRef(null);
  const sources = sourcesFor(scene.src, viewportWidth);

  /* ---- Playback: rate, start offset, and release on unmount ---- */
  useEffect(() => {
    const video = videoRef.current;
    if (!video) return undefined;

    // Slowing playback is how the busier clips are brought into the reference's
    // calm register - the shelves pan measured 12.4 motion/frame against the
    // reference's 0.16, so it runs at 0.55x.
    video.playbackRate = reducedMotion ? 1 : scene.videoRate ?? 1;

    // Two scenes reuse one file at different offsets, which saves a whole
    // download for a beat the viewer reads as new footage.
    if (scene.startAtSec && Math.abs(video.currentTime - scene.startAtSec) > 0.5) {
      try {
        video.currentTime = scene.startAtSec;
      } catch {
        // Seeking before metadata loads throws on some browsers; the
        // loadedmetadata handler below retries.
      }
    }

    return () => {
      /*
       * Release the decoder on unmount.
       *
       * Pausing alone is not enough: a paused <video> with a loaded buffer
       * still holds a hardware decoder and its frames in memory. Clearing src
       * and calling load() is what actually frees it - which is why skipping
       * the intro does not leave five clips resident.
       */
      try {
        video.pause();
        video.removeAttribute('src');
        video.load();
      } catch {
        // Nothing actionable if teardown fails; the element is going away.
      }
    };
  }, [scene.src, scene.videoRate, scene.startAtSec, reducedMotion]);

  /* ---- Play / pause follows phase, so offscreen scenes decode nothing ---- */
  useEffect(() => {
    const video = videoRef.current;
    if (!video) return;

    if (paused || phase === 'idle') {
      video.pause();
      return;
    }

    // Autoplay can still be refused even when muted; a rejected promise is not
    // an error worth surfacing, the poster simply remains visible.
    const attempt = video.play();
    if (attempt && typeof attempt.catch === 'function') {
      attempt.catch(() => {});
    }
  }, [phase, paused]);

  const isIncoming = phase === 'incoming';
  const isOutgoing = phase === 'outgoing';

  const enterTreatment = TREATMENTS[scene.enter] ?? TREATMENTS[TRANSITION.DIM];
  const exitTreatment = TREATMENTS[scene.exit] ?? TREATMENTS[TRANSITION.DIM];

  // The slow camera drift while a scene is active: interpolated by animating
  // between scaleFrom and scaleTo over the scene's whole screen time.
  const restingScale = isIncoming ? scene.scaleFrom ?? 1 : scene.scaleTo ?? 1;

  let style;
  if (isIncoming) {
    style = toStyle(enterTreatment.from, 1, 1800, reducedMotion);
  } else if (isOutgoing) {
    style = toStyle(exitTreatment.to, 1, 2000, reducedMotion);
  } else {
    // Active: neutral distortion, but still drifting toward scaleTo over the
    // full scene duration - a very slow move, like the reference's held shot.
    style = toStyle(AT_REST, restingScale, scene.durationMs ?? 6000, reducedMotion);
  }

  return (
    <div className="scene-layer gpu" style={{ ...style, zIndex }} aria-hidden="true">
      <video
        ref={videoRef}
        className="scene-video"
        poster={scene.poster}
        /* muted is mandatory: browsers refuse autoplay with audio, and the
           intro must never make noise unprompted. */
        muted
        /* playsInline stops iOS Safari taking the video fullscreen, which would
           destroy the composition entirely. */
        playsInline
        loop
        /* Incoming and active scenes fetch data; a scene still on screen only
           because it is exiting does not need more. */
        preload={phase === 'idle' ? 'none' : 'auto'}
        disablePictureInPicture
        onCanPlay={onReady}
        onLoadedMetadata={(event) => {
          if (scene.startAtSec) {
            try {
              event.currentTarget.currentTime = scene.startAtSec;
            } catch {
              /* ignore */
            }
          }
        }}
      >
        {sources.map((source) => (
          <source key={source.src} src={source.src} type={source.type} />
        ))}
      </video>

      {/* Shared grade: vignette plus warm wash. Applied to every scene so five
          clips of slightly different origin read as one continuous world. */}
      <div className="scene-grade" />

      {/* Per-scene darkening, from the config. This is what lets the sequence
          open in near-darkness and let light grow into it. */}
      {scene.dim > 0 && (
        <div
          className="pointer-events-none absolute inset-0 bg-ink-deep"
          style={{
            opacity: scene.dim,
            transition: `opacity ${scene.durationMs ?? 6000}ms linear`,
          }}
        />
      )}
    </div>
  );
}
