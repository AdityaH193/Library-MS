import { Link } from 'react-router-dom';

/**
 * Staff shortcuts. An item with `href` is an in-page anchor (e.g. #reservations);
 * one with `to` is a route.
 */
export default function QuickActions({ items }) {
  return (
    <nav aria-label="Quick actions" className="mb-14 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
      {items.map((item) => {
        const className = `group flex items-center justify-between gap-4 rounded-md border
                           border-ink-border bg-ink-card px-5 py-4 transition-colors duration-400
                           hover:border-amber-deep/60`;
        const body = (
          <>
            <span className="min-w-0">
              <span className="block font-sans text-sm text-parchment">{item.label}</span>
              {item.hint && (
                <span className="mt-0.5 block truncate font-sans text-xs text-faint">{item.hint}</span>
              )}
            </span>
            <span aria-hidden="true"
                  className="shrink-0 text-faint transition-transform duration-400
                             group-hover:translate-x-0.5 group-hover:text-amber">
              →
            </span>
          </>
        );
        return item.href
          ? <a key={item.label} href={item.href} className={className}>{body}</a>
          : <Link key={item.label} to={item.to} className={className}>{body}</Link>;
      })}
    </nav>
  );
}
