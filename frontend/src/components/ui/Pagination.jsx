/**
 * Page controls for PagedResponse results (0-based `page`).
 *
 * A compact window around the current page, so 40 pages do not render 40
 * buttons.
 */
export default function Pagination({ page, totalPages, onChange }) {
  if (totalPages <= 1) return null;

  const windowSize = Math.min(5, totalPages);
  const start = Math.max(0, Math.min(page - 2, totalPages - windowSize));
  const pages = Array.from({ length: windowSize }, (_, index) => start + index);

  return (
    <nav className="mt-14 flex flex-wrap items-center justify-center gap-2" aria-label="Pagination">
      <button type="button" className="btn-ghost px-3 py-2 text-xs"
              onClick={() => onChange(page - 1)} disabled={page === 0}>
        ← Previous
      </button>
      {start > 0 && <span aria-hidden="true" className="px-1 text-faint">…</span>}
      {pages.map((index) => (
        <button
          key={index}
          type="button"
          onClick={() => onChange(index)}
          aria-label={`Page ${index + 1}`}
          aria-current={index === page ? 'page' : undefined}
          className={`h-9 min-w-[2.25rem] rounded-md px-2 font-sans text-xs transition-colors
                      duration-400 ${
            index === page
              ? 'bg-amber text-on-accent'
              : 'text-mist hover:bg-ink-raised hover:text-parchment'
          }`}
        >
          {index + 1}
        </button>
      ))}
      {start + windowSize < totalPages && (
        <span aria-hidden="true" className="px-1 text-faint">…</span>
      )}
      <button type="button" className="btn-ghost px-3 py-2 text-xs"
              onClick={() => onChange(page + 1)} disabled={page >= totalPages - 1}>
        Next →
      </button>
    </nav>
  );
}
