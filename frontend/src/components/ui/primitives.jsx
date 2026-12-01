/**
 * ALORA UI primitives.
 *
 * Small, presentational, and the only place these visual patterns are defined.
 * Twenty pages sharing one Badge is what keeps a status pill identical on the
 * member dashboard and the admin table; twenty pages each styling their own is
 * how a design system quietly dies.
 *
 * Every colour here resolves to a token from tailwind.config.js. No hex values.
 */

/* ---------------------------------------------------------------------------
   Status badge
   ---------------------------------------------------------------------------
   One map covers every enum the backend can return - copy status, borrowing
   status, fine status, reservation status, user status - so a status never
   renders as unstyled text just because a page forgot to handle it.
*/
const STATUS_TONES = {
  /* Availability and copies. RESERVED and UNAVAILABLE are book-level states
     derived in BookCard from copy counts and the member's own reservations. */
  AVAILABLE: 'border-sage/40 bg-sage/12 text-sage',
  BORROWED: 'border-amber-deep/45 bg-amber/10 text-amber',
  RESERVED: 'border-lavender-deep/50 bg-lavender/12 text-lavender',
  UNAVAILABLE: 'border-ink-border bg-ink-raised text-faint',
  MAINTENANCE: 'border-lavender-deep/45 bg-lavender/10 text-lavender',
  DAMAGED: 'border-rust/40 bg-rust/10 text-rust',
  LOST: 'border-rust/40 bg-rust/12 text-rust',

  /* Borrowings */
  ACTIVE: 'border-sage/40 bg-sage/12 text-sage',
  RETURNED: 'border-ink-border bg-ink-raised text-mist',
  OVERDUE: 'border-rust/50 bg-rust/14 text-rust',

  /* Fines */
  UNPAID: 'border-rust/45 bg-rust/12 text-rust',
  PAID: 'border-sage/40 bg-sage/12 text-sage',
  WAIVED: 'border-lavender-deep/45 bg-lavender/10 text-lavender',

  /* Reservations */
  PENDING: 'border-ochre/45 bg-ochre/10 text-ochre',
  FULFILLED: 'border-sage/40 bg-sage/12 text-sage',
  CANCELLED: 'border-ink-border bg-ink-raised text-faint',
  EXPIRED: 'border-ink-border bg-ink-raised text-faint',

  /* Users */
  SUSPENDED: 'border-rust/45 bg-rust/12 text-rust',

  /* Roles */
  ADMIN: 'border-amber-deep/50 bg-amber/12 text-amber',
  LIBRARIAN: 'border-lavender-deep/50 bg-lavender/12 text-lavender',
  MEMBER: 'border-ink-border bg-ink-raised text-mist',

  /* Recommendation strategy */
  PERSONALIZED_TFIDF: 'border-amber-deep/50 bg-amber/12 text-amber',
  FALLBACK_POPULAR: 'border-lavender-deep/50 bg-lavender/12 text-lavender',
};

export function Badge({ status, children, className = '' }) {
  const tone = STATUS_TONES[status] ?? 'border-ink-border bg-ink-raised text-mist';
  return (
    <span className={`badge ${tone} ${className}`}>
      {children ?? formatEnum(status)}
    </span>
  );
}

/** ACTIVE -> Active, FALLBACK_POPULAR -> Fallback popular. */
export function formatEnum(value) {
  if (!value) return '';
  return value
    .toLowerCase()
    .replace(/_/g, ' ')
    .replace(/^./, (character) => character.toUpperCase());
}

/* ---------------------------------------------------------------------------
   Loading
   ---------------------------------------------------------------------------
   A ring rather than a spinning glyph, in amber, so loading reads as part of
   the product rather than a browser default.
*/
export function Spinner({ size = 'md', label = 'Loading' }) {
  const dimension = { sm: 'h-4 w-4', md: 'h-7 w-7', lg: 'h-10 w-10' }[size];
  return (
    <span role="status" aria-label={label} className="inline-flex">
      <span
        className={`${dimension} animate-spin rounded-full border-2
                    border-ink-border border-t-amber`}
      />
    </span>
  );
}

export function PageLoading({ label = 'Loading' }) {
  return (
    <div className="flex min-h-[45vh] flex-col items-center justify-center gap-4">
      <Spinner size="lg" label={label} />
      <p className="eyebrow">{label}</p>
    </div>
  );
}

/**
 * Skeleton rows.
 *
 * Preferred over a spinner for lists: it holds the layout, so content does not
 * jump when it arrives.
 */
export function SkeletonRows({ rows = 5, className = '' }) {
  return (
    <div className={`space-y-3 ${className}`}>
      {Array.from({ length: rows }).map((_, index) => (
        <div key={index} className="skeleton h-16 w-full" />
      ))}
    </div>
  );
}

export function SkeletonCards({ count = 6 }) {
  return (
    <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3">
      {Array.from({ length: count }).map((_, index) => (
        <div key={index} className="skeleton h-56 w-full rounded-xl" />
      ))}
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Empty and error states
   ---------------------------------------------------------------------------
   An empty list is a normal outcome, not a failure, so it gets the serif voice
   and a suggested next step rather than a bare "No data".
*/
export function EmptyState({ title, description, action, icon = '◈' }) {
  return (
    <div className="flex flex-col items-center justify-center rounded-xl border
                    border-dashed border-ink-border px-6 py-16 text-center">
      <span aria-hidden="true" className="mb-5 text-3xl text-amber-deep/60">
        {icon}
      </span>
      <h3 className="font-display text-xl text-parchment">{title}</h3>
      {description && (
        <p className="mt-2.5 max-w-sm font-sans text-sm leading-relaxed text-mist">
          {description}
        </p>
      )}
      {action && <div className="mt-6">{action}</div>}
    </div>
  );
}

export function ErrorState({ error, onRetry }) {
  const forbidden = error?.status === 403;
  return (
    <div className="rounded-xl border border-rust/30 bg-rust/[0.06] px-6 py-10 text-center">
      <h3 className="font-display text-xl text-parchment">
        {forbidden ? 'Not permitted' : 'Something went wrong'}
      </h3>
      <p className="mx-auto mt-2.5 max-w-md font-sans text-sm leading-relaxed text-mist">
        {error?.message ?? 'An unexpected error occurred.'}
      </p>
      {/* A 403 will never succeed on retry, so offering one would be a lie. */}
      {onRetry && !forbidden && (
        <button type="button" onClick={onRetry} className="btn-secondary mt-6">
          Try again
        </button>
      )}
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Headings and layout
   --------------------------------------------------------------------------- */

export function PageHeading({ eyebrow, title, description, action }) {
  return (
    <header className="mb-9 flex flex-wrap items-end justify-between gap-5">
      <div className="min-w-0">
        {eyebrow && <p className="eyebrow mb-2.5">{eyebrow}</p>}
        <h1 className="font-display text-[clamp(1.9rem,4vw,2.9rem)] font-normal
                       leading-tight text-parchment">
          {title}
        </h1>
        {description && (
          <p className="mt-3 max-w-2xl font-sans text-sm leading-relaxed text-mist">
            {description}
          </p>
        )}
      </div>
      {action && <div className="shrink-0">{action}</div>}
    </header>
  );
}

export function SectionHeading({ title, action, className = '' }) {
  return (
    <div className={`mb-5 flex items-center justify-between gap-4 ${className}`}>
      <h2 className="font-display text-xl font-normal text-parchment">{title}</h2>
      {action}
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Statistics
   ---------------------------------------------------------------------------
   Used across all three dashboards. The value uses the serif face: a large
   number is the most editorial element on a dashboard, and Playfair gives it
   weight that Inter cannot.
*/
export function StatCard({ label, value, hint, tone = 'default', icon }) {
  const valueTone = {
    default: 'text-parchment',
    amber: 'text-amber',
    lavender: 'text-lavender',
    success: 'text-sage',
    danger: 'text-rust',
  }[tone];

  return (
    <div className="card card-hover px-5 py-5">
      <div className="flex items-start justify-between gap-3">
        <p className="eyebrow">{label}</p>
        {icon && (
          <span aria-hidden="true" className="text-base text-amber-deep/70">
            {icon}
          </span>
        )}
      </div>
      <p className={`mt-3 font-display text-[2.1rem] leading-none ${valueTone}`}>
        {value ?? '—'}
      </p>
      {hint && <p className="mt-2.5 font-sans text-xs text-faint">{hint}</p>}
    </div>
  );
}

/** A labelled row, for detail panels. */
export function DetailRow({ label, children }) {
  return (
    <div className="flex items-baseline justify-between gap-6 border-b
                    border-ink-border/50 py-3 last:border-0">
      <dt className="font-sans text-xs uppercase tracking-[0.14em] text-faint">
        {label}
      </dt>
      <dd className="text-right font-sans text-sm text-parchment/90">{children}</dd>
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Formatting helpers
   ---------------------------------------------------------------------------
   Centralised so a date or an amount never renders two different ways on two
   different pages.
*/

/** ISO date -> "12 Sep 2026". Returns an em dash for null. */
export function formatDate(iso) {
  if (!iso) return '—';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleDateString(undefined, {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

/**
 * Money.
 *
 * The backend stores DECIMAL(10,2) and serialises it as a JSON number, so it
 * arrives here as a float. Formatting to exactly two decimals is what stops
 * 30.0 rendering as "30" beside 30.50 in the same column.
 *
 * The symbol belongs here rather than at the call sites: a bare "12.50" in a
 * fines column reads as a raw backend field, and twenty pages each prepending
 * their own symbol is how one of them ends up missing it.
 */
export function formatMoney(amount) {
  const value = Number(amount ?? 0);
  return `₹${Number.isFinite(value) ? value.toFixed(2) : '0.00'}`;
}

/** "in 6 days" / "4 days overdue" - the phrasing a member actually needs. */
export function formatDueLabel(dueDate, returnDate) {
  if (returnDate) return `Returned ${formatDate(returnDate)}`;
  if (!dueDate) return '—';
  const due = new Date(dueDate);
  const today = new Date();
  due.setHours(0, 0, 0, 0);
  today.setHours(0, 0, 0, 0);
  const days = Math.round((due - today) / 86_400_000);
  if (days < 0) return `${Math.abs(days)} day${Math.abs(days) === 1 ? '' : 's'} overdue`;
  if (days === 0) return 'Due today';
  if (days === 1) return 'Due tomorrow';
  return `Due in ${days} days`;
}
