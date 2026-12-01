import { Link } from 'react-router-dom';
import BookCover from './BookCover';
import { Badge } from '../ui/primitives';

/**
 * The one book card used across Home, Library, Recommendations and dashboards.
 *
 * Takes flat props so both API shapes fit: use `fromBook` for BookResponse and
 * `fromRecommendation` for RecommendedBook.
 */

/**
 * Book-level availability, derived only from what the API returns.
 *
 *   RESERVED    - the signed-in member holds a pending reservation (caller passes it)
 *   UNAVAILABLE - catalogued, but the library holds no copies
 *   BORROWED    - copies exist, every one is out
 *   AVAILABLE   - at least one copy on the shelf
 */
export function availabilityOf({ totalCopies, availableCopies, reserved }) {
  if (reserved) return 'RESERVED';
  if (!totalCopies) return 'UNAVAILABLE';
  return availableCopies > 0 ? 'AVAILABLE' : 'BORROWED';
}

const LABELS = {
  RESERVED: 'Reserved',
  UNAVAILABLE: 'Not held',
  BORROWED: 'All out',
};

export const fromBook = (book) => ({
  id: book.id,
  title: book.title,
  author: book.author?.fullName,
  category: book.category?.name,
  year: book.publicationYear,
  totalCopies: book.totalCopies,
  availableCopies: book.availableCopies,
});

export const fromRecommendation = (rec) => ({
  id: rec.bookId,
  title: rec.title,
  author: rec.authorName,
  category: rec.categoryName,
  year: rec.publicationYear,
  totalCopies: rec.totalCopies,
  availableCopies: rec.availableCopies,
});

export default function BookCard({
  id,
  title,
  author,
  category,
  year,
  totalCopies,
  availableCopies,
  reserved = false,
  footnote,
}) {
  const status = availabilityOf({ totalCopies, availableCopies, reserved });

  return (
    <Link
      to={`/app/books/${id}`}
      className="group flex flex-col rounded-md focus-visible:outline-offset-4"
    >
      <div className="transition-transform duration-400 ease-cinematic group-hover:-translate-y-1">
        <BookCover id={id} title={title} author={author} />
      </div>

      <div className="mt-3.5 min-w-0">
        <h3 className="line-clamp-2 font-display text-[1rem] leading-snug text-parchment
                       transition-colors duration-400 group-hover:text-amber-bright">
          {title}
        </h3>
        {author && <p className="mt-1 truncate font-sans text-xs text-mist">{author}</p>}

        <div className="mt-2.5 flex flex-wrap items-center justify-between gap-x-2 gap-y-1.5">
          <span className="min-w-0 truncate font-sans text-[0.64rem] uppercase
                           tracking-[0.12em] text-faint">
            {[category, year].filter(Boolean).join(' · ')}
          </span>
          <Badge status={status}>
            {status === 'AVAILABLE' ? `${availableCopies} available` : LABELS[status]}
          </Badge>
        </div>

        {footnote}
      </div>
    </Link>
  );
}

/** Responsive cover grid: 2 columns on phones up to 6 on wide screens. */
export function BookGrid({ children }) {
  return (
    <div className="grid grid-cols-2 gap-x-5 gap-y-10 sm:grid-cols-3 md:grid-cols-4
                    xl:grid-cols-6">
      {children}
    </div>
  );
}

export function BookGridSkeleton({ count = 12 }) {
  return (
    <BookGrid>
      {Array.from({ length: count }).map((_, index) => (
        <div key={index} aria-hidden="true">
          <div className="skeleton aspect-[2/3] w-full rounded-[3px]" />
          <div className="skeleton mt-3.5 h-4 w-4/5" />
          <div className="skeleton mt-2 h-3 w-1/2" />
        </div>
      ))}
    </BookGrid>
  );
}
