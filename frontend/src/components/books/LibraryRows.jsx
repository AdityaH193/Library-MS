import { Link } from 'react-router-dom';
import { api } from '../../lib/api';
import useApi from '../../hooks/useApi';
import useCategories from '../../hooks/useCategories';
import BookCard, { BookGrid, BookGridSkeleton, fromBook, fromRecommendation } from './BookCard';
import { EmptyState, ErrorState } from '../ui/primitives';

/**
 * Discovery rows shared by the signed-in landing page and the member home.
 *
 * Each row fetches its own data and handles loading, empty and error states, so
 * a page composes them without repeating that plumbing.
 */

function RowHeader({ id, title, note, action }) {
  return (
    <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
      <div className="min-w-0">
        <h2 id={id} className="font-display text-2xl font-normal text-parchment">{title}</h2>
        {note && (
          <p className="mt-1.5 max-w-2xl font-sans text-xs leading-relaxed text-faint">{note}</p>
        )}
      </div>
      {action}
    </div>
  );
}

/**
 * Recommendations, titled by what the backend actually did: a personalised
 * TF-IDF list is "Recommended for you"; the fallback is "Popular in the
 * library". The note is the backend's own `basis` text.
 */
export function RecommendationRow({ limit = 6, className = 'mb-16' }) {
  const recs = useApi((signal) => api.recommendations.mine(limit, signal), [limit]);
  const fallback = recs.data && recs.data.strategy !== 'PERSONALIZED_TFIDF';

  return (
    <section className={className} aria-labelledby="row-recs">
      <RowHeader
        id="row-recs"
        title={fallback ? 'Popular in the library' : 'Recommended for you'}
        note={recs.data?.basis}
        action={<Link to="/app/recommendations" className="btn-ghost text-xs">See all</Link>}
      />
      {recs.error ? (
        <ErrorState error={recs.error} onRetry={recs.reload} />
      ) : recs.loading && !recs.data ? (
        <BookGridSkeleton count={limit} />
      ) : (recs.data?.recommendations ?? []).length === 0 ? (
        <EmptyState title="No recommendations yet"
                    description="Borrow a few books and ALORA will suggest titles like them." />
      ) : (
        <BookGrid>
          {recs.data.recommendations.map((book) => (
            <BookCard key={book.bookId} {...fromRecommendation(book)} />
          ))}
        </BookGrid>
      )}
    </section>
  );
}

/** Newest catalogue entries (sort=id,desc). */
export function RecentlyAddedRow({ limit = 6, className = 'mb-16' }) {
  const recent = useApi(
    (signal) => api.books.search({ sort: 'id,desc', size: limit }, signal),
    [limit],
  );

  return (
    <section className={className} aria-labelledby="row-recent">
      <RowHeader
        id="row-recent"
        title="Recently added"
        action={<Link to="/app/browse?sort=id%2Cdesc" className="btn-ghost text-xs">View all</Link>}
      />
      {recent.error ? (
        <ErrorState error={recent.error} onRetry={recent.reload} />
      ) : recent.loading && !recent.data ? (
        <BookGridSkeleton count={limit} />
      ) : (recent.data?.content ?? []).length === 0 ? (
        <EmptyState title="The catalogue is empty" description="New titles will appear here." />
      ) : (
        <BookGrid>
          {recent.data.content.map((book) => <BookCard key={book.id} {...fromBook(book)} />)}
        </BookGrid>
      )}
    </section>
  );
}

/** Category links with real title counts. Renders nothing until there are any. */
export function CategoryList({ className = '' }) {
  const categories = useCategories();
  if ((categories.data ?? []).length === 0) return null;

  return (
    <section className={className} aria-labelledby="row-categories">
      <RowHeader id="row-categories" title="Browse by category" />
      <ul className="flex flex-wrap gap-2.5">
        {categories.data.map((category) => (
          <li key={category.name}>
            <Link
              to={`/app/browse?category=${encodeURIComponent(category.name)}`}
              className="inline-flex items-baseline gap-2 rounded-full border border-ink-border px-4
                         py-2 font-sans text-sm text-mist transition-colors duration-400
                         hover:border-amber-deep/60 hover:text-parchment"
            >
              {category.name}
              <span className="text-xs text-faint">
                {category.count} {category.count === 1 ? 'title' : 'titles'}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
