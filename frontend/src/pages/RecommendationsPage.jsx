import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../lib/api';
import useApi from '../hooks/useApi';
import BookCard, { BookGrid, BookGridSkeleton, fromRecommendation } from '../components/books/BookCard';
import { EmptyState, ErrorState } from '../components/ui/primitives';

/**
 * Recommendations, honest about how they were made.
 *
 *   PERSONALIZED_TFIDF - cosine similarity against the member's reading history;
 *                        scores and matched terms are real and shown
 *   FALLBACK_POPULAR   - no usable history; library-wide popularity, no score,
 *                        and the page never calls it personal
 *
 * Scores, matched terms and explanations render only when the API supplies them.
 */
export default function RecommendationsPage() {
  const [limit, setLimit] = useState(12);
  const { data, error, loading, reload } = useApi(
    (signal) => api.recommendations.mine(limit, signal),
    [limit],
  );

  const personalised = data?.strategy === 'PERSONALIZED_TFIDF';

  return (
    <div>
      <header className="mb-10 flex flex-wrap items-end justify-between gap-6">
        <div className="min-w-0 max-w-3xl">
          <p className="eyebrow mb-3">Recommendations</p>
          <h1 className="font-display text-[clamp(2rem,4.5vw,3.2rem)] font-normal leading-tight text-parchment">
            {data && !personalised ? 'Popular in the library' : 'Recommended for you'}
          </h1>
          {data && (
            <>
              <p className="mt-3 font-sans text-sm text-mist">
                {personalised
                  ? `Based on your reading history — ${data.historySize} ${
                      data.historySize === 1 ? 'title' : 'titles'
                    } borrowed.`
                  : 'Not personalised yet. These are general suggestions from across the library.'}
              </p>
              {data.basis && (
                <p className="mt-1.5 font-sans text-xs leading-relaxed text-faint">{data.basis}</p>
              )}
            </>
          )}
        </div>

        <div>
          <label htmlFor="rec-limit" className="sr-only">Number of recommendations</label>
          <select id="rec-limit" className="field w-auto py-2 text-xs" value={limit}
                  onChange={(event) => setLimit(Number(event.target.value))}>
            {[6, 12, 24].map((count) => (
              <option key={count} value={count}>{count} titles</option>
            ))}
          </select>
        </div>
      </header>

      {personalised && (
        <p className="mb-8 border-y border-ink-border/60 py-3 font-sans text-xs text-faint">
          Content-based matching · TF-IDF with cosine similarity · {data.catalogueSize} titles compared
        </p>
      )}

      {error ? (
        <ErrorState error={error} onRetry={reload} />
      ) : loading && !data ? (
        <BookGridSkeleton count={limit} />
      ) : (data?.recommendations ?? []).length === 0 ? (
        <EmptyState
          title="No recommendations yet"
          description="ALORA compares the books you borrow against the catalogue. Borrow a couple of titles to get started."
          action={<Link to="/app/browse" className="btn-primary">Explore the library</Link>}
        />
      ) : (
        <div aria-busy={loading} className={`transition-opacity duration-400 ${loading ? 'opacity-50' : ''}`}>
          <BookGrid>
            {data.recommendations.map((book) => (
              <BookCard key={book.bookId} {...fromRecommendation(book)} footnote={<Why book={book} />} />
            ))}
          </BookGrid>
        </div>
      )}

      {data?.recommendations?.some((book) => !book.available) && (
        <p className="mt-12 max-w-2xl font-sans text-xs leading-relaxed text-faint">
          Some suggestions have no copy on the shelf right now. Relevance and availability are
          separate - open a title to reserve it and be next in line.
        </p>
      )}
    </div>
  );
}

/** The reason for a match, exactly as returned. Renders nothing for fallback items. */
function Why({ book }) {
  const hasScore = book.similarityScore != null;
  const reason = book.explanation
    || (book.matchedTerms?.length > 0 ? `Shared themes: ${book.matchedTerms.join(', ')}` : null);
  if (!hasScore && !reason) return null;

  return (
    <div className="mt-2.5 space-y-1">
      {hasScore && (
        <p className="font-sans text-[0.68rem] text-amber">
          {Math.round(book.similarityScore * 100)}% match
        </p>
      )}
      {reason && <p className="line-clamp-3 font-sans text-[0.66rem] leading-relaxed text-faint">{reason}</p>}
    </div>
  );
}
