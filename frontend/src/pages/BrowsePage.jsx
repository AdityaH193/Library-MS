import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api } from '../lib/api';
import useApi from '../hooks/useApi';
import useCategories from '../hooks/useCategories';
import BookCard, { BookGrid, BookGridSkeleton, fromBook } from '../components/books/BookCard';
import Pagination from '../components/ui/Pagination';
import { EmptyState, ErrorState } from '../components/ui/primitives';

/**
 * The Library: search, category, availability, sort, pagination.
 *
 * One endpoint, `/api/books/search`, takes every filter as an optional
 * parameter. `q` matches title, description, ISBN, author and category.
 *
 * FILTER STATE LIVES IN THE URL, so a result is linkable, survives refresh and
 * works with the back button.
 *
 * Sort options are exactly the backend whitelist (title, year, id). There is no
 * author or popularity sort in the API, so none is offered.
 */

const SORT_OPTIONS = [
  { value: 'title', label: 'Title A–Z' },
  { value: 'title,desc', label: 'Title Z–A' },
  { value: 'id,desc', label: 'Recently added' },
  { value: 'newest', label: 'Newest published' },
  { value: 'oldest', label: 'Oldest published' },
];

const PAGE_SIZE = 18;

/** A URL param edited through a debounced draft, so typing is one request, not six. */
function useDebouncedParam(params, setParams, key, delay = 350) {
  const committed = params.get(key) ?? '';
  const [draft, setDraft] = useState(committed);

  // Follow external URL changes (clear filters, back button).
  useEffect(() => setDraft(committed), [committed]);

  useEffect(() => {
    if (draft === committed) return undefined;
    const timer = setTimeout(() => {
      setParams((current) => {
        const next = new URLSearchParams(current);
        if (draft) next.set(key, draft);
        else next.delete(key);
        next.delete('page');
        return next;
      }, { replace: true });
    }, delay);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draft]);

  return [draft, setDraft];
}

export default function BrowsePage() {
  const [params, setParams] = useSearchParams();
  const [moreOpen, setMoreOpen] = useState(
    () => Boolean(params.get('authorName') || params.get('yearFrom') || params.get('yearTo')),
  );

  const [qDraft, setQDraft] = useDebouncedParam(params, setParams, 'q');
  const [authorDraft, setAuthorDraft] = useDebouncedParam(params, setParams, 'authorName');
  const [fromDraft, setFromDraft] = useDebouncedParam(params, setParams, 'yearFrom');
  const [toDraft, setToDraft] = useDebouncedParam(params, setParams, 'yearTo');

  const q = params.get('q') ?? '';
  const category = params.get('category') ?? '';
  const authorName = params.get('authorName') ?? '';
  const available = params.get('available') ?? '';
  const yearFrom = params.get('yearFrom') ?? '';
  const yearTo = params.get('yearTo') ?? '';
  const sort = params.get('sort') ?? 'title';
  const page = Number(params.get('page') ?? 0);

  const setParam = (key, value) => {
    setParams((current) => {
      const next = new URLSearchParams(current);
      if (value === '' || value == null) next.delete(key);
      else next.set(key, String(value));
      if (key !== 'page') next.delete('page');
      return next;
    });
  };

  const clearAll = () => setParams({}, { replace: true });

  // The backend rejects an inverted range with a 400; catch it before asking.
  const invalidYears = yearFrom && yearTo && Number(yearFrom) > Number(yearTo);

  const request = useMemo(
    () => ({ q, category, authorName, available, yearFrom, yearTo, sort, page, size: PAGE_SIZE }),
    [q, category, authorName, available, yearFrom, yearTo, sort, page],
  );

  const { data, error, loading, reload } = useApi(
    (signal) => api.books.search(request, signal),
    [JSON.stringify(request)],
    { skip: Boolean(invalidYears) },
  );

  const categories = useCategories();

  // The member's own pending holds, so their cards read "Reserved".
  const reservations = useApi((signal) => api.reservations.mine(signal), []);
  const reservedIds = useMemo(
    () => new Set((reservations.data ?? [])
      .filter((reservation) => reservation.status === 'PENDING')
      .map((reservation) => reservation.bookId)),
    [reservations.data],
  );

  const advancedCount = [authorName, yearFrom, yearTo].filter(Boolean).length;
  const anyFilter = Boolean(q || category || available || advancedCount);

  return (
    <div>
      <header className="mb-8">
        <p className="eyebrow mb-2.5">Library</p>
        <h1 className="font-display text-[clamp(2rem,4.5vw,3.2rem)] font-normal leading-tight
                       text-parchment">
          The collection
        </h1>
      </header>

      {/* ---- Search ---- */}
      <div role="search" className="mb-6">
        <label htmlFor="catalogue-search" className="sr-only">Search the library</label>
        <div className="relative">
          <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor"
               strokeWidth="1.6" className="pointer-events-none absolute left-4 top-1/2 h-5 w-5
                                            -translate-y-1/2 text-faint">
            <circle cx="11" cy="11" r="7" />
            <path d="m20 20-3.5-3.5" strokeLinecap="round" />
          </svg>
          <input
            id="catalogue-search"
            type="search"
            className="field py-4 pl-12 text-base"
            value={qDraft}
            onChange={(event) => setQDraft(event.target.value)}
            placeholder="Search books, authors, categories…"
            autoComplete="off"
          />
        </div>
      </div>

      {/* ---- Categories ---- */}
      {(categories.data ?? []).length > 0 && (
        <div className="-mx-5 mb-6 overflow-x-auto px-5 sm:-mx-7 sm:px-7">
          <div className="flex gap-2 pb-1" role="group" aria-label="Filter by category">
            <CategoryChip active={!category} onClick={() => setParam('category', '')}>
              All
            </CategoryChip>
            {categories.data.map((item) => (
              <CategoryChip
                key={item.name}
                active={category === item.name}
                onClick={() => setParam('category', category === item.name ? '' : item.name)}
              >
                {item.name}
                <span className="ml-1.5 text-faint">{item.count}</span>
              </CategoryChip>
            ))}
          </div>
        </div>
      )}

      {/* ---- Toolbar ---- */}
      <div className="mb-8 flex flex-wrap items-center justify-between gap-3 border-y
                      border-ink-border/60 py-3">
        <p className="font-sans text-xs text-mist" aria-live="polite">
          {invalidYears
            ? 'The start year is after the end year.'
            : loading && !data
              ? 'Searching…'
              : data
                ? <>
                    {data.totalElements} {data.totalElements === 1 ? 'title' : 'titles'}
                    {q && <> for &ldquo;{q}&rdquo;</>}
                    {category && <> in {category}</>}
                  </>
                : null}
        </p>

        <div className="flex flex-wrap items-center gap-2">
          <label htmlFor="f-available" className="sr-only">Availability</label>
          <select id="f-available" className="field w-auto py-2 text-xs" value={available}
                  onChange={(event) => setParam('available', event.target.value)}>
            <option value="">Any availability</option>
            <option value="true">Available now</option>
            <option value="false">Not available now</option>
          </select>

          <label htmlFor="f-sort" className="sr-only">Sort by</label>
          <select id="f-sort" className="field w-auto py-2 text-xs" value={sort}
                  onChange={(event) => setParam('sort', event.target.value)}>
            {SORT_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>{option.label}</option>
            ))}
          </select>

          <button type="button" className="btn-ghost py-2 text-xs"
                  aria-expanded={moreOpen} aria-controls="more-filters"
                  onClick={() => setMoreOpen((open) => !open)}>
            More filters{advancedCount > 0 && ` (${advancedCount})`}
          </button>

          {anyFilter && (
            <button type="button" className="btn-ghost py-2 text-xs" onClick={clearAll}>
              Clear
            </button>
          )}
        </div>
      </div>

      {moreOpen && (
        <div id="more-filters" className="mb-8 grid grid-cols-1 gap-4 sm:grid-cols-3">
          <div>
            <label htmlFor="f-author" className="field-label">Author</label>
            <input id="f-author" className="field" value={authorDraft}
                   onChange={(event) => setAuthorDraft(event.target.value)}
                   placeholder="Any author" />
          </div>
          <div>
            <label htmlFor="f-from" className="field-label">Published from</label>
            <input id="f-from" type="number" inputMode="numeric" className="field"
                   value={fromDraft} onChange={(event) => setFromDraft(event.target.value)}
                   placeholder="1450" min="1450" max="2100"
                   aria-invalid={invalidYears || undefined} />
          </div>
          <div>
            <label htmlFor="f-to" className="field-label">Published to</label>
            <input id="f-to" type="number" inputMode="numeric" className="field"
                   value={toDraft} onChange={(event) => setToDraft(event.target.value)}
                   placeholder={String(new Date().getFullYear())} min="1450" max="2100"
                   aria-invalid={invalidYears || undefined} />
          </div>
        </div>
      )}

      {/* ---- Results ---- */}
      {invalidYears ? null : error ? (
        <ErrorState error={error} onRetry={reload} />
      ) : loading && !data ? (
        <BookGridSkeleton count={PAGE_SIZE} />
      ) : (data?.content ?? []).length === 0 ? (
        <EmptyState
          title="No books found"
          description={anyFilter
            ? 'Nothing matches these filters. Try a broader search.'
            : 'The catalogue is empty.'}
          action={anyFilter && (
            <button type="button" className="btn-secondary" onClick={clearAll}>
              Clear filters
            </button>
          )}
        />
      ) : (
        // Previous results stay visible (dimmed) while the next page loads, so
        // the grid never flashes empty between queries.
        <div aria-busy={loading}
             className={`transition-opacity duration-400 ${loading ? 'opacity-50' : ''}`}>
          <BookGrid>
            {data.content.map((book) => (
              <BookCard key={book.id} {...fromBook(book)} reserved={reservedIds.has(book.id)} />
            ))}
          </BookGrid>
          <Pagination
            page={data.page}
            totalPages={data.totalPages}
            onChange={(next) => {
              setParam('page', next);
              window.scrollTo(0, 0);
            }}
          />
        </div>
      )}
    </div>
  );
}

function CategoryChip({ active, onClick, children }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={`shrink-0 rounded-full border px-3.5 py-1.5 font-sans text-xs transition-colors
                  duration-400 ${
        active
          ? 'border-amber/50 bg-amber/10 text-amber-bright'
          : 'border-ink-border text-mist hover:border-amber-deep/60 hover:text-parchment'
      }`}
    >
      {children}
    </button>
  );
}
