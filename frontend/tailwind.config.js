/**
 * ALORA design system.
 *
 * Every colour, font and motion curve in the product resolves to a token
 * defined here. Nothing in a component hardcodes a hex value, which is what
 * keeps the colour grading identical across 20 pages instead of drifting one
 * component at a time.
 *
 * Palette: WARM IVORY + DEEP CHARCOAL + BURGUNDY. Pages are warm paper;
 * navigation, heroes, footers and selected panels are charcoal; burgundy is
 * the single interactive accent.
 *
 * THE LIGHT/DARK RHYTHM
 * ---------------------
 * Surface, text, accent and state colours are CSS variables, not fixed hexes.
 * `:root` holds the light values; the `.on-dark` class (see index.css)
 * redefines those same variables to their charcoal equivalents. So a component
 * written as `bg-ink-card text-parchment` renders ivory-on-charcoal inside a
 * dark section and charcoal-on-ivory everywhere else, with no variant classes
 * and no component edits. Put `.on-dark` on a section and everything inside it
 * - cards, borders, menus, badges, inputs - repaints itself.
 *
 * ponytail: the token NAMES `ink`, `parchment`, `amber` and `lavender` predate
 * this palette and are kept so ~20 files repaint without edits. They now mean
 * surface, primary-text, accent and secondary-accent respectively. Rename them
 * when those pages are next rewritten.
 */
const withAlpha = (variable) => `rgb(var(${variable}) / <alpha-value>)`;

export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        /* ---- Surfaces. Light by default, charcoal inside .on-dark ---- */
        ink: {
          // The page itself: warm ivory on light, deep charcoal on dark.
          DEFAULT: withAlpha('--c-ink'),
          // The dark anchor: navigation, scrims and overlays. Dark in both
          // modes, because it frames the page rather than sitting in it.
          deep: withAlpha('--c-ink-deep'),
          // Secondary bands - soft parchment on light.
          soft: withAlpha('--c-ink-soft'),
          // Cards sit a step ABOVE the page on light and a step below it on
          // dark, which is what makes a card read as lifted in either mode.
          card: withAlpha('--c-ink-card'),
          raised: withAlpha('--c-ink-raised'),
          border: withAlpha('--c-ink-border'),
        },

        /* ---- Text ---- */
        parchment: withAlpha('--c-parchment'), // primary
        mist: withAlpha('--c-mist'),           // secondary
        faint: withAlpha('--c-faint'),         // tertiary

        /* ---- Primary accent: deep burgundy (legacy name, see header) ---- */
        amber: {
          DEFAULT: withAlpha('--c-amber'),
          bright: withAlpha('--c-amber-bright'),
          deep: withAlpha('--c-amber-deep'),
          glow: withAlpha('--c-amber-glow'),
        },

        /* ---- Secondary accent: muted wine (legacy name, see header) ---- */
        lavender: {
          DEFAULT: withAlpha('--c-lavender'),
          bright: withAlpha('--c-lavender-bright'),
          deep: withAlpha('--c-lavender-deep'),
        },

        /* Text and icons that sit ON the burgundy accent. Ivory in both modes,
           which is exactly why it is not one of the flipped variables. */
        'on-accent': withAlpha('--c-on-accent'),

        /* ---- Browns. Physical objects (book bindings, the avatar) rather
           than surfaces, so they stay dark wood in both modes. ---- */
        walnut: {
          deep: '#2B1E17',    // espresso
          DEFAULT: '#5C4033', // walnut
          light: '#8B6B57',   // candlelit brown
          cream: '#C8B09A',   // muted warm cream, small text only
        },

        /* ---- Generated book covers: dark cloth bindings ---- */
        cloth: {
          espresso: '#2B1E17',
          walnut: '#3B2A21',
          mahogany: '#3A2220',
          umber: '#33291F',
          oak: '#44322A',
        },

        /* ---- State: muted, never saturated ---- */
        sage: withAlpha('--c-sage'),   // success: muted sage
        rust: withAlpha('--c-rust'),   // error / overdue: muted brick
        ochre: withAlpha('--c-ochre'), // warning / pending: tan, not gold
      },

      fontFamily: {
        // Elegant serif: branding, hero headings, literary quotes.
        display: ['"Playfair Display"', 'Georgia', 'Cambria', 'serif'],
        // Clean sans: forms, navigation, tables, dashboards.
        sans: ['Inter', 'system-ui', '-apple-system', 'Segoe UI', 'sans-serif'],
      },

      fontSize: {
        // Editorial display sizes, tracked tighter than Tailwind defaults
        // because Playfair at large sizes needs negative tracking to read well.
        'display-sm': ['2.5rem', { lineHeight: '1.1', letterSpacing: '-0.02em' }],
        'display': ['3.5rem', { lineHeight: '1.05', letterSpacing: '-0.025em' }],
        'display-lg': ['5rem', { lineHeight: '1', letterSpacing: '-0.03em' }],
        'display-xl': ['7rem', { lineHeight: '0.95', letterSpacing: '-0.035em' }],
      },

      letterSpacing: {
        // The ALORA wordmark and small-caps labels rely on wide tracking.
        brand: '0.42em',
        label: '0.18em',
      },

      transitionTimingFunction: {
        // Cinematic easing. The reference footage moves at 0.16 luminance
        // change per frame - essentially still - so interface motion has to be
        // unhurried to belong beside it. These curves start and end slowly.
        cinematic: 'cubic-bezier(0.22, 1, 0.36, 1)',
        'cinematic-in': 'cubic-bezier(0.64, 0, 0.78, 0)',
        veil: 'cubic-bezier(0.16, 1, 0.3, 1)',
      },

      transitionDuration: {
        400: '400ms',
        600: '600ms',
        900: '900ms',
        1200: '1200ms',
        2000: '2000ms',
      },

      /*
       * Only animations that are used as UTILITY CLASSES belong here.
       *
       * Tailwind emits @keyframes only for animations whose class it finds
       * while scanning source, so a keyframe referenced from an inline
       * `animation:` string is purged from the build and silently does
       * nothing. The quote and wordmark reveals are therefore built from
       * inline transitions in QuoteReveal and AloraReveal, not from keyframes.
       */
      keyframes: {
        /* Very slow push on a video layer, implying a moving camera. */
        'slow-push': {
          '0%': { transform: 'scale(1.04)' },
          '100%': { transform: 'scale(1.14)' },
        },
        /* Candle-like breathing for warm glows. */
        breathe: {
          '0%, 100%': { opacity: '0.55' },
          '50%': { opacity: '0.85' },
        },
        'fade-up': {
          '0%': { opacity: '0', transform: 'translateY(12px)' },
          '100%': { opacity: '1', transform: 'translateY(0)' },
        },
        shimmer: {
          '100%': { transform: 'translateX(100%)' },
        },
      },

      animation: {
        'slow-push': 'slow-push 14s linear forwards',
        breathe: 'breathe 6s ease-in-out infinite',
        'fade-up': 'fade-up 0.7s cubic-bezier(0.22,1,0.36,1) forwards',
        shimmer: 'shimmer 1.8s infinite',
      },

      backgroundImage: {
        // Vignette applied over every cinematic scene: it darkens the frame
        // edges so overlaid text stays readable without a flat scrim. This is
        // film grading rather than interface colour, so it stays dark in both
        // modes - it only ever sits over footage.
        vignette:
          'radial-gradient(ellipse at center, transparent 28%, rgba(8,7,6,0.55) 72%, rgba(8,7,6,0.94) 100%)',
        'amber-wash':
          'linear-gradient(to bottom, rgba(92,64,51,0.07), transparent 45%, rgba(8,7,6,0.5))',
        // A card's top-light. Flips with the theme: a pale sheen on a dark
        // card, a warm paper wash on a light one.
        'card-sheen': 'var(--card-sheen)',
      },

      boxShadow: {
        // Warm-tinted rather than neutral black, and far softer on light
        // surfaces: a heavy black drop shadow is the fastest way to make a
        // light interface look cheap.
        lift: 'var(--shadow-lift)',
        'amber-glow': 'var(--shadow-accent)',
        inset: 'var(--shadow-inset)',
      },
    },
  },
  plugins: [],
};
