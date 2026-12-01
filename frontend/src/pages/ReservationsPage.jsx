import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../lib/api';
import useApi, { useMutation } from '../hooks/useApi';
import {
  Badge,
  EmptyState,
  ErrorState,
  PageHeading,
  SkeletonRows,
  formatDate,
} from '../components/ui/primitives';

/**
 * A member's reservations.
 *
 * A reservation is a hold on a TITLE, never on a specific copy - so nothing on
 * this page names an accession number. That is the Phase 1 design showing
 * through: a member reserving a book does not care which of four identical
 * objects they receive, and pinning the hold to one copy would leave them
 * waiting for copy 3 while copies 1 and 2 came free.
 *
 * Cancelling sets status CANCELLED rather than deleting the row, so a cancelled
 * hold stays visible here instead of silently vanishing.
 */
export default function ReservationsPage({ embedded = false, source }) {
  // Inside My Library the parent owns the request.
  const own = useApi((signal) => api.reservations.mine(signal), [], { skip: Boolean(source) });
  const { data, error, loading, reload } = source ?? own;
  const cancel = useMutation((id) => api.reservations.cancel(id));
  const [notice, setNotice] = useState(null);

  const reservations = data ?? [];
  const active = reservations.filter((item) => item.status === 'PENDING');
  const closed = reservations.filter((item) => item.status !== 'PENDING');

  const handleCancel = async (id) => {
    const result = await cancel.run(id);
    setNotice(
      result.ok
        ? { tone: 'success', text: 'Reservation cancelled.' }
        : { tone: 'error', text: result.error.message },
    );
    if (result.ok) reload();
  };

  return (
    <div>
      {!embedded && (
        <PageHeading
          eyebrow="Holds"
          title="My reservations"
          description="Titles you are waiting for. A reservation is placed on a book, not on a particular copy."
        />
      )}

      {notice && (
        <div
          role="status"
          className={`mb-7 rounded-lg border px-4 py-3 font-sans text-sm
                      animate-fade-up ${
            notice.tone === 'success'
              ? 'border-sage/35 bg-sage/10 text-sage'
              : 'border-rust/35 bg-rust/10 text-rust'
          }`}
        >
          {notice.text}
        </div>
      )}

      {error ? (
        <ErrorState error={error} onRetry={reload} />
      ) : loading ? (
        <SkeletonRows rows={3} />
      ) : reservations.length === 0 ? (
        <EmptyState
          icon="◈"
          title="No reservations"
          description="When every copy of a book is on loan, you can reserve it and be next in line."
          action={<Link to="/app/browse" className="btn-primary">Browse books</Link>}
        />
      ) : (
        <>
          {active.length > 0 && (
            <section className="mb-11">
              <h2 className="mb-4 font-display text-xl text-parchment">Waiting</h2>
              <div className="space-y-3">
                {active.map((reservation) => (
                  <article
                    key={reservation.id}
                    className="card flex flex-wrap items-center justify-between gap-4
                               px-5 py-4"
                  >
                    <div className="min-w-0">
                      <Link
                        to={`/app/books/${reservation.bookId}`}
                        className="font-display text-lg text-parchment
                                   transition-colors duration-400
                                   hover:text-amber-bright"
                      >
                        {reservation.bookTitle}
                      </Link>
                      <p className="mt-1 font-sans text-xs text-faint">
                        {reservation.authorName}
                      </p>
                      <p className="mt-2.5 font-sans text-xs text-mist">
                        Reserved {formatDate(reservation.reservationDate)} · expires{' '}
                        {formatDate(reservation.expiryDate)}
                      </p>
                    </div>
                    <div className="flex items-center gap-3">
                      <Badge status={reservation.status} />
                      <button
                        type="button"
                        className="btn-danger text-xs"
                        disabled={cancel.pending}
                        onClick={() => handleCancel(reservation.id)}
                      >
                        Cancel
                      </button>
                    </div>
                  </article>
                ))}
              </div>
            </section>
          )}

          {closed.length > 0 && (
            <section>
              <h2 className="mb-4 font-display text-xl text-parchment">Past</h2>
              <div className="table-shell overflow-x-auto">
                <table className="w-full min-w-[32rem]">
                  <thead>
                    <tr>
                      <th className="th">Title</th>
                      <th className="th">Reserved</th>
                      <th className="th">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {closed.map((reservation) => (
                      <tr key={reservation.id}>
                        <td className="td">{reservation.bookTitle}</td>
                        <td className="td text-mist">
                          {formatDate(reservation.reservationDate)}
                        </td>
                        <td className="td">
                          <Badge status={reservation.status} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          )}
        </>
      )}
    </div>
  );
}
