import { Link } from 'react-router-dom';
import { api } from '../../lib/api';
import useApi from '../../hooks/useApi';
import { useAuth } from '../../context/AuthContext';
import Greeting from '../../components/dashboard/Greeting';
import StatStrip from '../../components/dashboard/StatStrip';
import BookCover from '../../components/books/BookCover';
import {
  CategoryList,
  RecentlyAddedRow,
  RecommendationRow,
} from '../../components/books/LibraryRows';
import {
  EmptyState,
  ErrorState,
  formatEnum,
  SectionHeading,
  SkeletonRows,
  formatDate,
  formatDueLabel,
  formatMoney,
} from '../../components/ui/primitives';

/**
 * A member's home: their shelf at a glance, what to read next, and the library.
 * Every figure comes from the member's own endpoints.
 */

const DUE_SOON_DAYS = 3;

function daysUntil(iso) {
  const due = new Date(iso);
  const today = new Date();
  due.setHours(0, 0, 0, 0);
  today.setHours(0, 0, 0, 0);
  return Math.round((due - today) / 86_400_000);
}

export default function MemberHome() {
  const { user } = useAuth();

  const loans = useApi((signal) => api.borrowings.mine(signal), []);
  const reservations = useApi((signal) => api.reservations.mine(signal), []);
  const outstanding = useApi((signal) => api.fines.outstanding(signal), []);

  const all = loans.data ?? [];
  const open = all
    .filter((loan) => !loan.returnDate)
    .sort((a, b) => a.dueDate.localeCompare(b.dueDate));
  const overdue = open.filter((loan) => loan.daysOverdue > 0);
  const dueSoon = open.filter((loan) => loan.daysOverdue === 0 && daysUntil(loan.dueDate) <= DUE_SOON_DAYS);
  const returned = all
    .filter((loan) => loan.returnDate)
    .sort((a, b) => b.returnDate.localeCompare(a.returnDate));
  const recentlyBorrowed = [...all]
    .sort((a, b) => b.borrowDate.localeCompare(a.borrowDate) || b.id - a.id)
    .slice(0, 6);
  const pending = (reservations.data ?? []).filter((item) => item.status === 'PENDING');
  const owed = Number(outstanding.data?.outstanding ?? 0);
  const loansLoading = loans.loading && !loans.data;

  return (
    <div>
      <Greeting eyebrow="Member" name={user?.firstName}>
        Your shelf, what is due, and what to read next.
      </Greeting>

      <StatStrip items={[
        {
          label: 'Current loans',
          value: open.length,
          hint: overdue.length ? `${overdue.length} overdue` : 'None overdue',
          tone: overdue.length ? 'danger' : undefined,
          loading: loansLoading,
        },
        { label: 'Due soon', value: dueSoon.length, hint: `Within ${DUE_SOON_DAYS} days`, loading: loansLoading },
        {
          label: 'Reservations',
          value: pending.length,
          hint: 'Waiting for a copy',
          loading: reservations.loading && !reservations.data,
        },
        {
          label: 'Outstanding fines',
          value: formatMoney(owed),
          hint: owed > 0 ? 'Settled at the desk' : 'Nothing owed',
          tone: owed > 0 ? 'danger' : undefined,
          loading: outstanding.loading && !outstanding.data,
        },
      ]} />

      <RecommendationRow />

      {/* ---- Due dates + recently borrowed ---- */}
      <div className="mb-16 grid grid-cols-1 gap-12 lg:grid-cols-[1fr_1.1fr]">
        <section aria-labelledby="due-heading">
          <SectionHeading
            title={<span id="due-heading">Upcoming due dates</span>}
            action={<Link to="/app/my-library" className="btn-ghost text-xs">My Library</Link>}
          />
          {loans.error ? (
            <ErrorState error={loans.error} onRetry={loans.reload} />
          ) : loansLoading ? (
            <SkeletonRows rows={3} />
          ) : open.length === 0 ? (
            <EmptyState
              title="No current loans"
              description="Borrow a book and its due date will appear here."
              action={<Link to="/app/browse" className="btn-primary">Explore the library</Link>}
            />
          ) : (
            <ol className="divide-y divide-ink-border/60 border-y border-ink-border/60">
              {open.slice(0, 6).map((loan) => {
                const late = loan.daysOverdue > 0;
                const soon = !late && daysUntil(loan.dueDate) <= DUE_SOON_DAYS;
                return (
                  <li key={loan.id}
                      className={`flex items-center justify-between gap-4 py-3.5 ${
                        late ? 'border-l-2 border-l-rust pl-3' : ''
                      }`}>
                    <div className="min-w-0">
                      <Link to={`/app/books/${loan.bookId}`}
                            className="block truncate font-display text-base text-parchment
                                       transition-colors duration-400 hover:text-amber-bright">
                        {loan.bookTitle}
                      </Link>
                      <p className="truncate font-sans text-xs text-faint">{loan.authorName}</p>
                    </div>
                    <div className="shrink-0 text-right">
                      <p className={`font-sans text-xs ${
                        late ? 'text-rust' : soon ? 'text-parchment' : 'text-mist'
                      }`}>
                        {formatDueLabel(loan.dueDate)}
                      </p>
                      <p className="mt-0.5 font-sans text-[0.68rem] text-faint">{formatDate(loan.dueDate)}</p>
                    </div>
                  </li>
                );
              })}
            </ol>
          )}
        </section>

        <section aria-labelledby="recent-borrowed-heading">
          <SectionHeading title={<span id="recent-borrowed-heading">Recently borrowed</span>} />
          {loansLoading ? (
            <SkeletonRows rows={2} />
          ) : recentlyBorrowed.length === 0 ? (
            <p className="font-sans text-sm text-faint">Nothing borrowed yet.</p>
          ) : (
            <ul className="grid grid-cols-3 gap-3 sm:grid-cols-6">
              {recentlyBorrowed.map((loan) => (
                <li key={loan.id}>
                  <Link to={`/app/books/${loan.bookId}`} className="group block rounded-sm">
                    <div className="transition-transform duration-400 ease-cinematic group-hover:-translate-y-1">
                      <BookCover id={loan.bookId} title={loan.bookTitle} author={loan.authorName} size="sm" />
                    </div>
                    <p className="mt-2 font-sans text-[0.66rem] text-faint">
                      {loan.returnDate ? `Returned ${formatDate(loan.returnDate)}` : 'On loan'}
                    </p>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>

      {/* ---- Borrowing history ---- */}
      <section className="mb-16" aria-labelledby="history-heading">
        <SectionHeading
          title={<span id="history-heading">Borrowing history</span>}
          action={returned.length > 0 && (
            <Link to="/app/my-library?tab=history" className="btn-ghost text-xs">Full history</Link>
          )}
        />
        {loansLoading ? (
          <SkeletonRows rows={3} />
        ) : returned.length === 0 ? (
          <p className="font-sans text-sm text-faint">Books you return will be kept here.</p>
        ) : (
          <div className="table-shell overflow-x-auto">
            <table className="w-full min-w-[36rem]">
              <thead>
                <tr>
                  {['Book', 'Borrowed', 'Returned', 'Fine'].map((label) => (
                    <th key={label} scope="col" className="th">{label}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {returned.slice(0, 5).map((loan) => (
                  <tr key={loan.id}>
                    <td className="td">
                      <Link to={`/app/books/${loan.bookId}`}
                            className="font-display text-base text-parchment hover:text-amber-bright">
                        {loan.bookTitle}
                      </Link>
                      <span className="mt-0.5 block font-sans text-xs text-faint">{loan.authorName}</span>
                    </td>
                    <td className="td text-mist">{formatDate(loan.borrowDate)}</td>
                    <td className="td text-mist">{formatDate(loan.returnDate)}</td>
                    <td className="td text-mist">
                      {loan.fine
                        ? `${formatMoney(loan.fine.amount)} · ${formatEnum(loan.fine.status)}`
                        : '—'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <RecentlyAddedRow />
      <CategoryList />
    </div>
  );
}
