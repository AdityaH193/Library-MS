import { useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { api } from '../lib/api';
import useApi, { useMutation } from '../hooks/useApi';
import { useAuth } from '../context/AuthContext';
import BookCover from '../components/books/BookCover';
import BookCard, {
  BookGrid,
  BookGridSkeleton,
  availabilityOf,
  fromRecommendation,
} from '../components/books/BookCard';
import {
  Badge,
  DetailRow,
  ErrorState,
  PageLoading,
  SectionHeading,
  SkeletonRows,
  formatDate,
  formatDueLabel,
  formatMoney,
} from '../components/ui/primitives';

/**
 * A single title: cover, details, availability, the actions this user can
 * actually take, similar books, and (for staff) its physical copies.
 *
 * ACTIONS FOLLOW THE BACKEND'S RULES using data the API gives us:
 *   - your open loan of this title   -> Return, and Renew unless overdue
 *   - your pending reservation       -> Cancel reservation
 *   - a copy on the shelf            -> Borrow   (a hold is refused while one is)
 *   - copies exist, all out          -> Reserve  (borrowing would be refused)
 *   - no copies held                 -> nothing to offer
 *   - membership not ACTIVE          -> nothing to offer
 * Rules the API cannot reveal ahead of time (loan limit, renewal cap, someone
 * else waiting) surface as the backend's own message.
 *
 * The member never picks a copy: borrowing posts a book id and the backend
 * chooses an available copy under a row lock.
 */
export default function BookDetailPage() {
  const { id } = useParams();
  const bookId = Number(id);
  const navigate = useNavigate();
  const { user, isStaff } = useAuth();
  const [notice, setNotice] = useState(null);

  const book = useApi((signal) => api.books.get(id, signal), [id]);
  const similar = useApi((signal) => api.recommendations.similarTo(id, 6, signal), [id]);
  const copies = useApi((signal) => api.copies.list(id, signal), [id], { skip: !isStaff });
  const loans = useApi((signal) => api.borrowings.mine(signal), []);
  const reservations = useApi((signal) => api.reservations.mine(signal), []);

  const borrow = useMutation(() => api.borrowings.borrow(bookId));
  const reserve = useMutation(() => api.reservations.create(bookId));
  const renew = useMutation((loanId) => api.borrowings.renew(loanId));
  const giveBack = useMutation((loanId) => api.borrowings.returnBook(loanId));
  const cancel = useMutation((holdId) => api.reservations.cancel(holdId));

  // Following a "similar book" link keeps this component mounted; don't show the
  // previous title's details while the next one loads.
  if (book.error) return <ErrorState error={book.error} onRetry={book.reload} />;
  if (!book.data || book.data.id !== bookId) return <PageLoading label="Opening book" />;

  const { title, isbn, description, publicationYear, author, category,
          totalCopies, availableCopies } = book.data;

  const openLoan = (loans.data ?? []).find((loan) => loan.bookId === bookId && !loan.returnDate);
  const hold = (reservations.data ?? [])
    .find((reservation) => reservation.bookId === bookId && reservation.status === 'PENDING');
  const accountPaused = user?.status && user.status !== 'ACTIVE';
  const status = availabilityOf({ totalCopies, availableCopies, reserved: Boolean(hold) });
  const busy = borrow.pending || reserve.pending || renew.pending || giveBack.pending || cancel.pending;

  const run = async (mutation, arg, describe) => {
    const result = await mutation.run(arg);
    setNotice(result.ok
      ? { tone: 'success', text: describe(result.data) }
      : { tone: 'error', text: result.error.message });
    book.reload();
    loans.reload();
    reservations.reload();
    if (isStaff) copies.reload();
  };

  let actions;
  if (accountPaused) {
    actions = (
      <p className="font-sans text-sm leading-relaxed text-mist">
        Your membership is {user.status.toLowerCase()}, so borrowing and reserving are paused.
        Please contact the library.
      </p>
    );
  } else if (loans.loading && !loans.data) {
    actions = <div className="skeleton h-11 w-full rounded-lg" />;
  } else if (openLoan) {
    const late = openLoan.daysOverdue > 0;
    actions = (
      <>
        <p className="font-sans text-sm text-parchment">On your shelf</p>
        <p className={`mt-1 font-sans text-xs ${late ? 'text-rust' : 'text-mist'}`}>
          {formatDueLabel(openLoan.dueDate)} · due {formatDate(openLoan.dueDate)}
        </p>
        {late && openLoan.currentFine != null && (
          <p className="mt-1 font-sans text-xs text-faint">
            {formatMoney(openLoan.currentFine)} would be charged if returned today.
          </p>
        )}
        <div className="mt-5 flex flex-wrap gap-3">
          {!late && (
            <button type="button" className="btn-secondary flex-1" disabled={busy}
                    onClick={() => run(renew, openLoan.id,
                      (loan) => `Renewed. Now due ${formatDate(loan.dueDate)}.`)}>
              {renew.pending ? 'Renewing…' : 'Renew'}
            </button>
          )}
          <button type="button" className="btn-primary flex-1" disabled={busy}
                  onClick={() => run(giveBack, openLoan.id, (loan) => (loan.fine
                    ? `Returned. A fine of ${formatMoney(loan.fine.amount)} was charged.`
                    : 'Returned. Thank you.'))}>
            {giveBack.pending ? 'Returning…' : 'Return'}
          </button>
        </div>
      </>
    );
  } else if (hold) {
    actions = (
      <>
        <p className="font-sans text-sm text-parchment">You have reserved this title</p>
        <p className="mt-1 font-sans text-xs text-mist">Hold expires {formatDate(hold.expiryDate)}</p>
        <button type="button" className="btn-secondary mt-5 w-full" disabled={busy}
                onClick={() => run(cancel, hold.id, () => 'Reservation cancelled.')}>
          {cancel.pending ? 'Cancelling…' : 'Cancel reservation'}
        </button>
      </>
    );
  } else if (availableCopies > 0) {
    actions = (
      <button type="button" className="btn-primary w-full py-3" disabled={busy}
              onClick={() => run(borrow, undefined,
                (loan) => `Borrowed. Collect copy ${loan.accessionNumber} — due ${formatDate(loan.dueDate)}.`)}>
        {borrow.pending ? 'Borrowing…' : 'Borrow'}
      </button>
    );
  } else if (totalCopies > 0) {
    actions = (
      <>
        <button type="button" className="btn-secondary w-full py-3" disabled={busy}
                onClick={() => run(reserve, undefined,
                  (reservation) => `Reserved. Your hold expires ${formatDate(reservation.expiryDate)}.`)}>
          {reserve.pending ? 'Reserving…' : 'Reserve'}
        </button>
        <p className="mt-3 font-sans text-xs text-faint">Every copy is out. Reserve to be next in line.</p>
      </>
    );
  } else {
    actions = (
      <p className="font-sans text-sm leading-relaxed text-mist">
        The library holds no copies of this title yet, so it cannot be borrowed or reserved.
      </p>
    );
  }

  return (
    <div>
      <button type="button" onClick={() => navigate(-1)}
              className="mb-8 font-sans text-xs text-faint transition-colors duration-400 hover:text-parchment">
        ← Back
      </button>

      <div className="grid grid-cols-1 gap-10 md:grid-cols-[minmax(0,14rem)_1fr] lg:grid-cols-[minmax(0,17rem)_1fr] lg:gap-16">
        {/* ---- Cover ---- */}
        <div className="mx-auto w-44 sm:w-52 md:mx-0 md:w-full">
          <div className="md:sticky md:top-24">
            <BookCover id={bookId} title={title} author={author?.fullName} size="lg" />
          </div>
        </div>

        {/* ---- Details ---- */}
        <div className="min-w-0">
          {category?.name && <p className="eyebrow mb-3">{category.name}</p>}
          <h1 className="font-display text-[clamp(2rem,4.5vw,3.3rem)] font-normal leading-[1.1] text-parchment">
            {title}
          </h1>
          {author?.fullName && <p className="mt-3 font-sans text-base text-mist">{author.fullName}</p>}

          <div className="mt-9 grid grid-cols-1 gap-10 xl:grid-cols-[1fr_20rem]">
            <div className="min-w-0">
              {description ? (
                <p className="max-w-2xl font-sans text-[0.95rem] leading-[1.8] text-mist">{description}</p>
              ) : (
                <p className="font-sans text-sm text-faint">No description has been catalogued for this title.</p>
              )}
              <dl className="mt-9 max-w-md">
                <DetailRow label="Author">{author?.fullName ?? '—'}</DetailRow>
                <DetailRow label="Category">{category?.name ?? '—'}</DetailRow>
                <DetailRow label="Published">{publicationYear ?? '—'}</DetailRow>
                <DetailRow label="ISBN"><span className="font-mono text-xs">{isbn}</span></DetailRow>
              </dl>
            </div>

            <aside aria-labelledby="availability-heading"
                   className="on-dark h-fit rounded-xl border border-ink-border bg-ink-card
                              px-6 py-6 shadow-lift">
              <div className="flex items-center justify-between gap-3">
                <h2 id="availability-heading" className="eyebrow">Availability</h2>
                <Badge status={status}>
                  {{ AVAILABLE: 'Available', BORROWED: 'All out', RESERVED: 'Reserved', UNAVAILABLE: 'Not held' }[status]}
                </Badge>
              </div>
              <p className="mt-4 font-display text-3xl leading-none text-parchment">
                {totalCopies === 0 ? 'Not held' : `${availableCopies} of ${totalCopies}`}
              </p>
              <p className="mt-1.5 font-sans text-xs text-faint">
                {totalCopies === 0
                  ? 'No physical copies'
                  : availableCopies > 0 ? 'copies on the shelf' : 'every copy is on loan'}
              </p>

              {notice && (
                <p role="status"
                   className={`mt-5 rounded-md border px-3.5 py-2.5 font-sans text-xs leading-relaxed ${
                     notice.tone === 'success'
                       ? 'border-sage/35 bg-sage/10 text-sage'
                       : 'border-rust/35 bg-rust/10 text-rust'
                   }`}>
                  {notice.text}
                </p>
              )}

              <div className="mt-6">{actions}</div>
            </aside>
          </div>

          {/* ---- Copies: staff only (the endpoint is staff-only) ---- */}
          {isStaff && (
            <section className="mt-16">
              <SectionHeading title="Physical copies" />
              {copies.error ? (
                <ErrorState error={copies.error} onRetry={copies.reload} />
              ) : copies.loading && !copies.data ? (
                <SkeletonRows rows={3} />
              ) : (copies.data ?? []).length === 0 ? (
                <p className="font-sans text-sm text-faint">The library holds no copies of this title.</p>
              ) : (
                <div className="table-shell overflow-x-auto">
                  <table className="w-full min-w-[22rem]">
                    <thead>
                      <tr>
                        <th scope="col" className="th">Accession</th>
                        <th scope="col" className="th">Status</th>
                      </tr>
                    </thead>
                    <tbody>
                      {copies.data.map((copy) => (
                        <tr key={copy.id}>
                          <td className="td font-mono text-xs">{copy.accessionNumber}</td>
                          <td className="td"><Badge status={copy.status} /></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          )}

          {/* ---- Similar ---- */}
          <section className="mt-16">
            <SectionHeading title="Similar books" />
            {similar.error ? (
              <ErrorState error={similar.error} onRetry={similar.reload} />
            ) : similar.loading && !similar.data ? (
              <BookGridSkeleton count={6} />
            ) : (similar.data?.recommendations ?? []).length === 0 ? (
              <p className="font-sans text-sm text-faint">
                Nothing in the catalogue is closely related to this title yet.
              </p>
            ) : (
              <BookGrid>
                {similar.data.recommendations.map((related) => (
                  <BookCard
                    key={related.bookId}
                    {...fromRecommendation(related)}
                    footnote={related.similarityScore != null && (
                      <p className="mt-2 font-sans text-[0.68rem] text-amber">
                        {Math.round(related.similarityScore * 100)}% similar
                        {related.matchedTerms?.length > 0 && (
                          <span className="block text-faint">{related.matchedTerms.slice(0, 3).join(', ')}</span>
                        )}
                      </p>
                    )}
                  />
                ))}
              </BookGrid>
            )}
          </section>
        </div>
      </div>
    </div>
  );
}
