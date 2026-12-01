/**
 * Theme contrast check.  `node scripts/check-contrast.mjs`
 *
 * ALORA renders the same components on warm ivory and on charcoal, switched by
 * the `.on-dark` class redefining the colour variables (see src/index.css).
 * The failure mode of that design is silent: a token flips meaning, some text
 * lands at 2:1 against its new background, and nothing errors - it just becomes
 * unreadable on one half of the product.
 *
 * So this reads the variables straight out of index.css and checks the pairs
 * that actually occur in the UI, in both modes, against WCAG AA.
 */
import { readFileSync } from 'node:fs';

const css = readFileSync(new URL('../src/index.css', import.meta.url), 'utf8');

/** Pull `--c-x: r g b;` declarations out of a named block. */
function readVars(selector) {
  const block = css.slice(css.indexOf(selector));
  const body = block.slice(block.indexOf('{') + 1, block.indexOf('\n  }'));
  const vars = {};
  for (const [, name, value] of body.matchAll(/--(c-[\w-]+):\s*([\d\s]+);/g)) {
    vars[name] = value.trim().split(/\s+/).map(Number);
  }
  return vars;
}

const light = readVars(':root {');
const dark = readVars('.on-dark {');

/** WCAG relative luminance. */
const luminance = ([r, g, b]) =>
  [r, g, b]
    .map((channel) => channel / 255)
    .map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4))
    .reduce((sum, c, i) => sum + c * [0.2126, 0.7152, 0.0722][i], 0);

const contrast = (fg, bg) => {
  const [a, b] = [luminance(fg), luminance(bg)].sort((x, y) => y - x);
  return (a + 0.05) / (b + 0.05);
};

/*
 * `ACCENT_TEXT` is what `text-amber` actually resolves to. On charcoal the
 * `.on-dark .text-amber` rule in index.css steps it up to the lighter wine,
 * because the fill value is too dark to read there - so the check has to
 * follow the same indirection or it would be testing a colour that never
 * renders.
 */
const ACCENT_TEXT = { light: 'c-amber', dark: 'c-amber-bright' };

/*
 * [text token, background token, minimum].
 *
 * 4.5 is AA for body and the small metadata this UI is full of; 3.0 is AA for
 * large text, and the low bars are non-text boundaries like borders.
 */
const PAIRS = [
  ['c-parchment', 'c-ink', 4.5],
  ['c-parchment', 'c-ink-card', 4.5],
  ['c-parchment', 'c-ink-raised', 4.5],
  ['c-mist', 'c-ink', 4.5],
  ['c-mist', 'c-ink-card', 4.5],
  ['c-faint', 'c-ink', 4.0],
  ['c-faint', 'c-ink-card', 4.0],
  // Primary button, at rest and hovered.
  ['c-on-accent', 'c-amber', 4.5],
  ['c-on-accent', 'c-btn-hover', 4.5],
  // Accent text, per the indirection above.
  ['@accent', 'c-ink', 4.5],
  ['@accent', 'c-ink-card', 4.5],
  ['c-lavender', 'c-ink', 4.5],
  ['c-sage', 'c-ink', 4.5],
  ['c-rust', 'c-ink', 4.5],
  ['c-ochre', 'c-ink', 4.5],
  ['c-ink-border', 'c-ink', 1.3],
  ['c-amber-deep', 'c-ink', 1.5],
];

const hex = (rgb) => '#' + rgb.map((c) => c.toString(16).padStart(2, '0')).join('').toUpperCase();

let failures = 0;
for (const [mode, vars] of [['light', light], ['dark', dark]]) {
  console.log(`\n  ${mode}`);
  for (const [token, bg, min] of PAIRS) {
    const fg = token === '@accent' ? ACCENT_TEXT[mode] : token;
    const ratio = contrast(vars[fg], vars[bg]);
    const ok = ratio >= min;
    if (!ok) failures += 1;
    console.log(
      `  ${ok ? 'ok  ' : 'FAIL'} ${fg.padEnd(16)} on ${bg.padEnd(14)} ` +
        `${hex(vars[fg])} on ${hex(vars[bg])}  ${ratio.toFixed(2)}:1 (min ${min})`,
    );
  }
}

// The navigation is charcoal on every page, so its text is read against
// ink-deep from the dark set no matter which mode the page below is in.
const nav = contrast(dark['c-parchment'], dark['c-ink-deep']);
console.log(`\n  nav: parchment on ink-deep  ${nav.toFixed(2)}:1`);
if (nav < 4.5) failures += 1;

console.log(failures === 0 ? '\nAll pairs pass.\n' : `\n${failures} pair(s) below target.\n`);
process.exit(failures === 0 ? 0 : 1);
