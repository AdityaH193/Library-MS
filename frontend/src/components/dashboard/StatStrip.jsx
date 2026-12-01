/**
 * A band of figures divided by hairlines, instead of a card per number.
 *
 * Cells flex-grow, so an incomplete last row still fills the band edge to edge.
 *
 * @param items [{ label, value, hint, tone: 'danger' | undefined, loading }]
 */
const TONES = {
  danger: 'text-rust',
  muted: 'text-mist',
};

export default function StatStrip({ items, className = 'mb-12' }) {
  return (
    <dl className={`flex flex-wrap gap-px overflow-hidden rounded-md border border-ink-border/70
                    bg-ink-border/70 ${className}`}>
      {items.map((item) => (
        <div key={item.label} className="min-w-[9.5rem] flex-1 bg-ink px-5 py-5">
          <dt className="eyebrow">{item.label}</dt>
          <dd className={`mt-3 font-display text-[2rem] leading-none ${TONES[item.tone] ?? 'text-parchment'}`}>
            {item.loading
              ? <span className="skeleton inline-block h-7 w-12 align-middle" aria-label="Loading" />
              : item.value ?? '—'}
          </dd>
          {item.hint && !item.loading && (
            <dd className="mt-2 font-sans text-xs text-faint">{item.hint}</dd>
          )}
        </div>
      ))}
    </dl>
  );
}
