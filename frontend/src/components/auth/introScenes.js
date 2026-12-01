/**
 * ALORA cinematic intro - scene configuration.
 *
 * Data only. No JSX, no DOM, no React. `CinematicIntro` reads this and renders
 * it, which means the sequence can be retimed or reordered without touching
 * rendering logic - and it can be unit tested as a plain object.
 *
 * ---------------------------------------------------------------------------
 * WHY THESE CLIPS, IN THIS ORDER
 * ---------------------------------------------------------------------------
 * All nine uploaded clips were inspected frame by frame and measured for mean
 * luminance, saturation, dominant hue and inter-frame motion. Three were
 * excluded for breaking visual continuity with ALORA's dark, warm identity:
 *
 *   - burning book       16.8% luminance, but a book being destroyed is the
 *                        wrong symbol for a library product
 *   - study room         24.1% luminance, hue 41 degrees, green-dominant
 *   - typewriter outdoors 35.0% luminance, daylight, green grass
 *
 * The reference recording measured 15.8% luminance, hue 18 degrees, and just
 * 0.16 luminance change per frame - essentially a held shot. That is the single
 * most useful thing it tells us: premium feel here comes from restraint and
 * layered depth, not from busy movement. So every scene below runs its footage
 * slowly and lets slow CSS transforms supply the camera motion.
 *
 * ---------------------------------------------------------------------------
 * TRANSITION VOCABULARY
 * ---------------------------------------------------------------------------
 * Scenes overlap: the outgoing scene is still animating while the incoming one
 * begins, so one shot appears to transform into the next rather than cross-fade
 * over it. Each scene names an `enter` and `exit` treatment, combining scale,
 * translate, blur and clip-path. Deliberately NOT a plain opacity swap.
 */

/** Motion treatments. Values are consumed by CinematicScene as inline styles. */
export const TRANSITION = {
  /** Opens from darkness with a slow push in - the world arriving. */
  EMERGE: 'emerge',
  /** Camera continues forward past the subject: scale up + soften. */
  PUSH_THROUGH: 'pushThrough',
  /** A vertical iris that opens like a book cover lifting. */
  BOOK_OPEN: 'bookOpen',
  /** Lateral drift with parallax - used across the shelves. */
  DRIFT: 'drift',
  /** Everything recedes and darkens toward the ALORA reveal. */
  RECEDE: 'recede',
  /** Light drains out of frame. */
  DIM: 'dim',
};

/**
 * The sequence.
 *
 * `src` omits the resolution suffix and extension; the player appends
 * `-1080.mp4` / `-720.mp4` (and a `.webm` source where one exists and is
 * genuinely smaller) based on viewport width.
 *
 * `videoRate` below 1 slows playback. The shelves pan and macro pages measured
 * 12.4 and 9.3 motion per frame against the reference's 0.16, so they are
 * slowed hard to sit in the same calm register.
 *
 * `durationMs` is scene screen time; `overlapMs` is how long the next scene has
 * already begun animating before this one finishes.
 */
export const SCENES = [
  {
    id: 'library',
    src: 'library-candlelight',
    poster: '/alora/poster/library-candlelight.jpg',
    // Measured 8.9% luminance, hue 11 degrees, 0.49 motion/frame - the calmest
    // and warmest clip, and the closest in spirit to the reference.
    durationMs: 6200,
    overlapMs: 1600,
    videoRate: 0.85,
    enter: TRANSITION.EMERGE,
    exit: TRANSITION.PUSH_THROUGH,
    // A held frame: the candle does the moving, the camera barely breathes.
    scaleFrom: 1.06,
    scaleTo: 1.14,
    // Extra darkening on top of the shared grade, so the sequence opens in
    // near-darkness and light grows into it.
    dim: 0.34,
    caption: null,
  },

  {
    id: 'shelves',
    src: 'shelves-spines',
    poster: '/alora/poster/shelves-spines.jpg',
    // 14.6% luminance / 68% saturation / hue 14 - almost exactly the reference
    // grade, so this is the scene that sets the palette.
    durationMs: 6000,
    overlapMs: 1700,
    // 12.4 motion/frame raw. At 0.55x it reads as a slow glide past the spines
    // instead of a whip pan.
    videoRate: 0.55,
    enter: TRANSITION.DRIFT,
    exit: TRANSITION.PUSH_THROUGH,
    scaleFrom: 1.18,
    scaleTo: 1.04,
    dim: 0.2,
    caption: null,
  },

  {
    id: 'book',
    src: 'pages-macro',
    poster: '/alora/poster/pages-macro.jpg',
    // The only true book close-up. Was the brightest clip at 39.6% luminance,
    // so a grade is baked into the encode bringing it to roughly 13%, which
    // puts it beside the candlelit and pages-on-black scenes.
    durationMs: 5200,
    overlapMs: 1500,
    videoRate: 0.6,
    enter: TRANSITION.PUSH_THROUGH,
    exit: TRANSITION.BOOK_OPEN,
    scaleFrom: 1.02,
    scaleTo: 1.1,
    dim: 0.16,
    caption: null,
  },

  {
    id: 'quote-one',
    src: 'pages-turning',
    poster: '/alora/poster/pages-turning.jpg',
    // Pages turning on PURE BLACK (8.1% luminance). The black background is why
    // this carries the first quote: the words sit in real void, and the scene
    // composites into darkness with nothing to hide.
    durationMs: 8200,
    overlapMs: 1800,
    videoRate: 0.7,
    enter: TRANSITION.BOOK_OPEN,
    exit: TRANSITION.DRIFT,
    scaleFrom: 1.1,
    scaleTo: 1.0,
    dim: 0.1,
    quote: {
      text: 'There is no friend as loyal as a book.',
      attribution: 'Ernest Hemingway',
      // The quote waits for the pages to begin moving, then rises.
      appearAtMs: 1500,
      holdMs: 4200,
    },
  },

  {
    id: 'quote-two',
    src: 'pages-turning',
    // Same file, a LATER segment - one download serves two distinct beats,
    // which is 2.8 MB saved for a scene the viewer reads as new footage.
    startAtSec: 6.2,
    poster: '/alora/poster/pages-turning.jpg',
    durationMs: 8000,
    overlapMs: 2000,
    videoRate: 0.62,
    enter: TRANSITION.DRIFT,
    exit: TRANSITION.RECEDE,
    scaleFrom: 1.0,
    scaleTo: 1.12,
    dim: 0.22,
    quote: {
      text: 'A reader lives a thousand lives before he dies.',
      attribution: 'George R.R. Martin',
      appearAtMs: 1200,
      holdMs: 4000,
    },
  },

  {
    id: 'darkness',
    src: 'dark-particles',
    poster: '/alora/poster/dark-particles.jpg',
    // 1.6% luminance - effectively black with drifting motes of light. The
    // sequence does not cut to black; it dissolves into this, so the ALORA
    // wordmark has something alive behind it rather than a dead rectangle.
    durationMs: 7000,
    overlapMs: 0,
    videoRate: 0.8,
    enter: TRANSITION.RECEDE,
    exit: TRANSITION.DIM,
    scaleFrom: 1.12,
    scaleTo: 1.0,
    dim: 0.45,
    // The brand reveal rides on this scene rather than being its own black
    // screen, which keeps the transition into the login form continuous.
    reveal: {
      wordmark: 'ALORA',
      tagline: 'Discover. Borrow. Explore.',
      appearAtMs: 1800,
    },
  },
];

/** Total intro runtime, accounting for overlap between scenes. */
export const TOTAL_DURATION_MS = SCENES.reduce(
  (total, scene, index) =>
    total + scene.durationMs - (index < SCENES.length - 1 ? scene.overlapMs : 0),
  0,
);

/**
 * Shortened sequence for `prefers-reduced-motion`.
 *
 * Not simply the full sequence with animation disabled: a motion-sensitive
 * viewer held on a frozen 35-second intro is worse off than one shown a brief,
 * calm version. This keeps the opening frame and the brand reveal, drops the
 * middle, and removes all camera movement.
 */
export const REDUCED_MOTION_SCENES = [
  {
    ...SCENES[0],
    durationMs: 2200,
    overlapMs: 700,
    videoRate: 1,
    scaleFrom: 1,
    scaleTo: 1,
    enter: TRANSITION.DIM,
    exit: TRANSITION.DIM,
  },
  {
    ...SCENES[SCENES.length - 1],
    durationMs: 4200,
    overlapMs: 0,
    videoRate: 1,
    scaleFrom: 1,
    scaleTo: 1,
    enter: TRANSITION.DIM,
    exit: TRANSITION.DIM,
    reveal: { ...SCENES[SCENES.length - 1].reveal, appearAtMs: 600 },
  },
];

/**
 * Resolve the right encode for a viewport.
 *
 * 720p below 900 CSS px saves roughly 60% of the bytes on the devices least
 * likely to have bandwidth to spare, and at that size the difference is not
 * visible. WebM is offered first only for the clips where VP9 actually came out
 * smaller than H.264 - for two clips it did not, and serving a larger file to
 * save a format war would be pointless.
 */
const WEBM_AVAILABLE = new Set([
  'library-candlelight',
  'shelves-spines',
  'pages-turning',
  'dark-particles',
]);

export function sourcesFor(src, viewportWidth) {
  const tier = viewportWidth && viewportWidth < 900 ? '720' : '1080';
  const sources = [];
  // WebM only exists at 1080; on mobile the 720 mp4 is smaller than the 1080
  // webm anyway, so mobile never pays for the larger file.
  if (tier === '1080' && WEBM_AVAILABLE.has(src)) {
    sources.push({ src: `/alora/video/${src}-1080.webm`, type: 'video/webm' });
  }
  sources.push({ src: `/alora/video/${src}-${tier}.mp4`, type: 'video/mp4' });
  return sources;
}
