import { Link } from 'react-router-dom';
import {
  Badge,
  EmptyState,
  ErrorState,
  SkeletonRows,
  formatDate,
  formatMoney,
} from '../ui/primitives';

/**
 * Operational tables for the librarian and admin dashboards.
 *
 * Each takes a `useApi` result as `state` so the dashboard owns its requests and
 * two panels never fetch the same list twice.
 */

function Frame({ state, rows, emptyTitle, emptyText, minWidth, head, children }) {
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  if (state.loading && !state.data) return <SkeletonRows rows={4} />;
  if (rows.length === 0) return <EmptyState title={emptyTitle} description={emptyText} />;
  return (
    <div className="table-shell overflow-x-auto">
      <table className="w-full" style={{ minWidth }}>
        <thead>
          <tr>{head.map((label) => <th key={label} scope="col" className="th">{label}</th>)}</tr>
        </thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  );
}

function BookCell({ id, title, sub }) {
  return (
    <td className="td">
      <Link to={`/app/books/${id}`}
            className="font-display text-base text-parchment transition-colors duration-400
                       hover:text-amber-bright">
        {title}
      </Link>
      {sub && <span className="mt-0.5 block font-sans text-xs text-faint">{sub}</span>}
    </td>
  );
}

/** Newest loans first. Open loans past their due date show as OVERDUE. */
export function RecentBorrowings({ state, limit = 8 }) {
  const rows = [...(state.data ?? [])]
    .sort((a, b) => b.borrowDate.localeCompare(a.borrowDate) || b.id - a.id)
    .slice(0, limit);

  return (
    <Frame state={state} rows={rows} minWidth="44rem"
           emptyTitle="No borrowings yet" emptyText="Loans will appear here as books are issued."
           head={['Book', 'Member', 'Borrowed', 'Due', 'Status']}>
      {rows.map((loan) => (
        <tr key={loan.id}>
          <BookCell id={loan.bookId} title={loan.bookTitle} sub={loan.authorName} />
          <td className="td">{loan.userName}</td>
          <td className="td text-mist">{formatDate(loan.borrowDate)}</td>
          <td className="td text-mist">{formatDate(loan.dueDate)}</td>
          <td className="td">
            <Badge status={!loan.returnDate && loan.daysOverdue > 0 ? 'OVERDUE' : loan.status} />
          </td>
        </tr>
      ))}
    </Frame>
  );
}

/** Most overdue first. */
export function OverdueLoans({ state, limit = 8 }) {
  const rows = [...(state.data ?? [])]
    .sort((a, b) => b.daysOverdue - a.daysOverdue)
    .slice(0, limit);

  return (
    <Frame state={state} rows={rows} minWidth="42rem"
           emptyTitle="Nothing overdue"
           emptyText="Every book on loan is within its loan period."
           head={['Book', 'Member', 'Due', 'Overdue', 'Accrued']}>
      {rows.map((loan) => (
        <tr key={loan.id}>
          <BookCell id={loan.bookId} title={loan.bookTitle} sub={`Copy ${loan.accessionNumber}`} />
          <td className="td">
            {loan.userName}
            <span className="mt-0.5 block font-sans text-xs text-faint">{loan.userEmail}</span>
          </td>
          <td className="td text-mist">{formatDate(loan.dueDate)}</td>
          <td className="td text-rust">
            {loan.daysOverdue} day{loan.daysOverdue === 1 ? '' : 's'}
          </td>
          <td className="td text-mist">
            {loan.currentFine != null ? formatMoney(loan.currentFine) : '—'}
          </td>
        </tr>
      ))}
    </Frame>
  );
}

/** Pending holds, longest-waiting first. */
export function PendingReservations({ state, limit = 8 }) {
  const rows = (state.data ?? [])
    .filter((reservation) => reservation.status === 'PENDING')
    .sort((a, b) => a.reservationDate.localeCompare(b.reservationDate))
    .slice(0, limit);

  return (
    <Frame state={state} rows={rows} minWidth="36rem"
           emptyTitle="No active reservations"
           emptyText="Members reserve titles when every copy is out."
           head={['Book', 'Member', 'Reserved', 'Expires']}>
      {rows.map((reservation) => (
        <tr key={reservation.id}>
          <BookCell id={reservation.bookId} title={reservation.bookTitle} sub={reservation.authorName} />
          <td className="td">{reservation.userName}</td>
          <td className="td text-mist">{formatDate(reservation.reservationDate)}</td>
          <td className="td text-mist">{formatDate(reservation.expiryDate)}</td>
        </tr>
      ))}
    </Frame>
  );
}
