# ALORA — Frontend

**Discover. Borrow. Explore.**

React + Vite + Tailwind client for the Library Management System backend.

---

## Running it

The backend must be running first (see `../backend/README.md`).

```bash
npm install
npm run dev      # http://localhost:5173
```

`vite.config.js` proxies `/api` to `http://localhost:8080`, so the browser stays
on one origin — no CORS preflight on every request, and no chance of a CORS
misconfiguration masking a real bug. For a deployed build, set `VITE_API_URL`.

```bash
npm run build    # -> dist/
npm run preview
```

Build output: **30 kB gzipped** app JS, 54 kB React, 7 kB CSS.

---

## Visual identity

Every colour, font and easing curve resolves to a token in `tailwind.config.js`.
No component hardcodes a hex value — that is what keeps the grading identical
across twenty pages.

| Role | Token | Value |
|---|---|---|
| Primary background | `ink` | `#0B0A0C` |
| Deep background | `ink-deep` | `#070609` |
| Secondary surface | `ink-soft` | `#15131A` |
| Cards | `ink-card` | `#1B1820` |
| Primary accent | `amber` | `#D9A05B` |
| Secondary accent | `lavender` | `#9B8FB5` |
| Primary text | `parchment` | `#F2EBE2` |
| Secondary text | `mist` | `#A8A2AE` |
| Success / error | `sage` / `rust` | `#7D9B76` / `#B5685E` |

**The palette is derived from the footage, not chosen alongside it.** The
reference recording measures ~15.8% mean luminance at hue 18°, so the accent is a
warm amber rather than a bright gold, and every surface sits in a narrow band of
near-black. The interface has to look like it belongs in the same room as the
video.

Type: **Playfair Display** for branding, hero headings and quotes; **Inter** for
forms, navigation, tables and dashboards. Only the weights actually used are
loaded.

---

## The cinematic intro

```
src/components/auth/
  introScenes.js       sequence as DATA - no JSX, no DOM, unit-testable
  CinematicIntro.jsx   orchestration: timing, overlap, video lifecycle
  CinematicScene.jsx   one scene: video layer + grade + transition treatment
  QuoteReveal.jsx      per-word literary quote reveal
  AloraReveal.jsx      the wordmark
  SkipIntro.jsx        skip control + progress hairline
```

### What the reference taught us

The uploaded reference is **one continuous, nearly motionless shot** of an
illustrated Gothic library. Measured across its runtime it changes by **0.16
luminance per frame** — against 12.40 for the busiest content clip. It is **77×
calmer**.

So it does not demonstrate elaborate transitions. It demonstrates that premium
feel comes from **held, layered, atmospheric restraint**. Two consequences run
through the whole implementation:

1. Motion comes from slow CSS transforms we control, never from busy footage.
2. High-motion clips are slowed (the shelves pan runs at **0.55×**) so they sit
   in the same calm register.

### Footage selection

Nine clips were inspected frame by frame and measured for luminance, saturation,
hue and inter-frame motion. **Four were excluded** for breaking continuity with
ALORA's dark, warm identity:

| Excluded | Measured | Why |
|---|---|---|
| Burning book | 16.8% lum | A book being destroyed is the wrong symbol for a library |
| Study room | 24.1% lum, hue 41° | Green-dominant |
| Typewriter outdoors | 35.0% lum | Daylight, green grass |

The five survivors, and their roles:

| Scene | Clip | Measured | Why this one |
|---|---|---|---|
| 1. Dark library | candlelit books | 8.9% lum, 0.49 motion | Calmest and warmest; the candle *is* the amber accent |
| 2. Shelves | spines pan | 14.6% lum, hue 14° | Almost exactly the reference grade |
| 3. Book close-up | macro pages | graded to ~13% | Only true book close-up |
| 4. Quote one | pages on **black** | 8.1% lum | Black background — the quote sits in real void |
| 5. Quote two | same file, later offset | — | One download, two beats: 2.8 MB saved |
| 6. Darkness → ALORA | bokeh particles | 1.6% lum | Already near-black; the logo emerges from drifting light |

The macro-pages clip was the brightest in the whole set at **39.6%** — brighter
than two of the excluded clips. It is warm cream rather than green, so a grade
(`-0.17` brightness, `1.22` contrast, `0.78` saturation, warm balance) brings it
to ~13% without fighting its hue. That grade is **baked into the encode**, not
applied in CSS, because a CSS filter on a playing 1080p video costs GPU every
frame.

### Transition vocabulary

Scenes **overlap** — the outgoing scene is still animating while the next enters,
so one shot appears to transform into the next rather than cross-fade over it.
That overlap is the whole difference from a slideshow.

| Treatment | What it combines |
|---|---|
| `EMERGE` | opacity + scale 1.10→1 + 14 px blur — the eye adjusting to a dim room |
| `PUSH_THROUGH` | outgoing scales to 1.28 and softens while incoming arrives at 0.92 and sharpens — the camera travelling past the subject |
| `BOOK_OPEN` | `clip-path: inset(46% 0)` opening outward — a cover lifting |
| `DRIFT` | lateral translate + scale, two layers at different depths |
| `RECEDE` | pull back and darken toward the reveal |
| `DIM` | light drains out |

All four properties animate over one matched duration on
`cubic-bezier(0.22, 1, 0.36, 1)`, which is what makes a combined move read as
one gesture instead of four animations.

### The quote reveal

Four things stop it looking like a heading on a video:

- **words animate independently**, staggered 90 ms, so the line *assembles*
- **each word starts blurred and low**, resolving like a rack focus
- **the scrim is shaped**, a radial gradient behind the words only — a flat
  overlay would read as a UI panel
- **it leaves by moving on**, drifting up and defocusing

### Video lifecycle (the performance part)

Five 1080p clips total ~9 MB. Mounting them all would queue every byte against
first paint and hold five hardware decoders at once.

Instead a **sliding window of at most three scenes** is mounted:

```
previous (exiting)   current (playing)   next (buffering)
```

Everything outside the window is unmounted, and cleanup **clears the element's
`src` and calls `load()`** — pausing alone leaves a decoder and its buffer
resident. **First paint costs one clip: 1.01 MB, not 9.**

Skipping clears every timer and drops the window to nothing, so no hidden clip
keeps downloading behind the login form.

### Reduced motion

`prefers-reduced-motion` gets a **genuinely shorter sequence** — two scenes,
~6 s — not the full 35 s frozen. A motion-sensitive viewer held on a static
40-second intro is worse off than one shown a brief version. Transforms, blur and
clip animation are stripped; only opacity remains.

### Intro frequency

Shown once per **session** (`sessionStorage`). Someone who mistypes a password
should not sit through the film again, but a genuinely new visit still gets it.
A "Replay intro" link is offered on the auth page.

---

## Production video recommendations

Current assets: **124.7 MB of 4K source → 9.25 MB** on the 1080p path.

```
1080p H.264  CRF 26, preset slow, -an, +faststart    desktop
720p  H.264  CRF 28                                   < 900 px viewport
1080p VP9    CRF 36                                    where smaller than H.264
poster JPEG  q6                                        shown while buffering
```

Four things worth knowing:

1. **VP9 is not always smaller.** On two clips it came out *larger* than H.264
   (2.87 MB vs 1.80 MB on the soft, grainy macro footage), so those WebM variants
   were deleted. Serving a bigger file to win a format argument is pointless —
   measure per clip.
2. **Trim before you scale.** Each scene needs 5–11 s; encoding full clips would
   have roughly tripled the payload.
3. **Audio is stripped** (`-an`). Autoplay requires muted anyway.
4. **`+faststart`** moves the moov atom to the front so playback begins before
   the file finishes downloading.

For a real deployment, additionally: serve from a CDN with far-future cache
headers (the filenames are stable), consider AV1 for another ~30% where browser
support allows, and add a `240p` variant behind `navigator.connection.saveData`.

---

## Architecture

```
src/
  components/
    auth/       cinematic intro + login/register forms
    layout/     AppShell - nav, account menu, mobile drawer
    ui/         primitives.jsx - Badge, StatCard, EmptyState, formatters
  context/      AuthContext - user, roles, sign in/out
  hooks/        useApi, useMutation, useReducedMotion, useViewportWidth
  lib/          api.js - one thin fetch wrapper over every backend endpoint
  pages/        14 pages, grouped by audience
```

### Route guards are not the security boundary

`RequireAuth` and `RequireRole` control what **renders**. Every real decision is
enforced by Spring Security — a member who types `/app/analytics` reaches the
component and then receives a 403, which the page surfaces as "Not permitted".
Role flags in `AuthContext` come from the user object the API returns, **not**
decoded from the JWT, because a token payload is only base64 and anything read
from it client-side is attacker-controlled.

### Honesty in the UI

Several places deliberately refuse to overstate what the backend did:

- **Recommendations** show `strategy`. A `FALLBACK_POPULAR` list is labelled as
  library-wide popularity, and `similarityScore` is **absent from the JSON**
  rather than faked as 0 — so no "0% match" is ever rendered.
- **Explanations** list the terms that actually drove the cosine score, taken
  from the dot product. Never "you liked this author".
- **Fines** have no pay button for members, because only staff can settle one —
  the page says money changes hands at the desk.
- **Availability** is counted copies, never a boolean. A title with no copies
  says "No copies held" rather than pretending to be on loan.

### Token storage

`localStorage`, with the trade-off stated in `lib/api.js`: an XSS bug would
expose the token. Mitigations that apply are React's escaping-by-default, no
`dangerouslySetInnerHTML` on server data, and the short `app.jwt.expiration-ms`.
Closing it properly needs an httpOnly refresh cookie, which is a backend change.

---

## Pages

| Route | Page | Access |
|---|---|---|
| `/` | Landing | public |
| `/auth` | Cinematic intro → login / register | public |
| `/app` | Dashboard (member + staff panels) | authenticated |
| `/app/browse` | Search, filters, pagination, sorting | authenticated |
| `/app/books/:id` | Book detail, copies, similar books | authenticated |
| `/app/recommendations` | TF-IDF recommendations | authenticated |
| `/app/loans` | Current loans + history, return, renew | authenticated |
| `/app/reservations` | Holds, cancel | authenticated |
| `/app/fines` | Own fines (read-only) | authenticated |
| `/app/profile` | Editable name / phone | authenticated |
| `/app/manage/books` | Catalogue CRUD | LIBRARIAN, ADMIN |
| `/app/manage/copies` | Physical inventory | LIBRARIAN, ADMIN |
| `/app/manage/circulation` | Issue, return, renew, settle fines | LIBRARIAN, ADMIN |
| `/app/analytics` | Library analytics + charts | LIBRARIAN, ADMIN |
| `/app/admin/users` | Users, roles, status, create staff | ADMIN |

---

## Accessibility

- Skip-to-content link, and Escape skips the intro
- The intro is `aria-hidden` decoration with one clear screen-reader statement
- Amber focus rings (`:focus-visible` only), never the default blue
- Form errors linked by `aria-describedby`, `aria-invalid` on failed fields
- `prefers-reduced-motion` honoured globally **and** branched on in JS
- Autofill overridden so Chrome's pale yellow does not destroy the dark forms

---

## Known gaps

- **No visual regression testing.** The layout was verified by build and by
  exercising every endpoint, not by screenshot comparison.
- **Author and category are entered as IDs** in the catalogue form. The backend
  exposes no author/category list endpoints, so searchable pickers are not
  possible yet.
- **No password reset or self-service password change.** Neither endpoint exists;
  both screens say so rather than opening a form that cannot work.
- **No role removal.** The API can grant a role but not revoke one.
