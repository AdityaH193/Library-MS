import { api } from '../../lib/api';
import useApi from '../../hooks/useApi';
import { useAuth } from '../../context/AuthContext';
import Greeting from '../../components/dashboard/Greeting';
import StatStrip from '../../components/dashboard/StatStrip';
import QuickActions from '../../components/dashboard/QuickActions';
import {
  OverdueLoans,
  PendingReservations,
  RecentBorrowings,
} from '../../components/dashboard/StaffTables';
import { ErrorState, SectionHeading } from '../../components/ui/primitives';

/**
 * The librarian's desk: stock, what is overdue, what was just issued, and who is
 * waiting. Figures are database aggregates from /api/analytics/overview.
 *
 * ponytail: /api/borrowings/all and /reservations/all return every row and the
 * tables show the newest few; add server-side paging when circulation grows.
 */
export default function LibrarianDashboard() {
  const { user } = useAuth();

  const overview = useApi((signal) => api.analytics.overview(signal), []);
  const borrowings = useApi((signal) => api.borrowings.all(signal), []);
  const overdue = useApi((signal) => api.borrowings.overdue(signal), []);
  const reservations = useApi((signal) => api.reservations.all(signal), []);

  const catalog = overview.data?.catalog;
  const borrowing = overview.data?.borrowing;
  const pending = overview.data?.reservations?.pendingReservations;
  const loading = overview.loading && !overview.data;

  return (
    <div>
      <Greeting eyebrow="Librarian" name={user?.firstName}>
        Stock, circulation and holds at a glance.
      </Greeting>

      {overview.error && (
        <div className="mb-10"><ErrorState error={overview.error} onRetry={overview.reload} /></div>
      )}

      <StatStrip items={[
        { label: 'Titles', value: catalog?.totalBooks, loading },
        { label: 'Copies', value: catalog?.totalCopies, loading },
        { label: 'Available', value: catalog?.availableCopies, hint: 'On the shelf', loading },
        { label: 'On loan', value: catalog?.borrowedCopies, loading },
        {
          label: 'Overdue',
          value: borrowing?.overdueBorrowings,
          tone: borrowing?.overdueBorrowings > 0 ? 'danger' : undefined,
          loading,
        },
        { label: 'Reservations', value: pending, hint: 'Waiting', loading },
      ]} />

      <QuickActions items={[
        { label: 'Add book', hint: 'Catalogue a new title', to: '/app/manage/books' },
        { label: 'Manage copies', hint: 'Stock and condition', to: '/app/manage/copies' },
        { label: 'View borrowings', hint: 'Issue, return, renew', to: '/app/manage/circulation' },
        { label: 'Reservations', hint: 'Members waiting', href: '#reservations' },
      ]} />

      <section id="overdue" className="mb-14 scroll-mt-24">
        <SectionHeading title="Overdue books" />
        <OverdueLoans state={overdue} />
      </section>

      <section className="mb-14">
        <SectionHeading title="Recent borrowings" />
        <RecentBorrowings state={borrowings} />
      </section>

      <section id="reservations" className="scroll-mt-24">
        <SectionHeading title="Active reservations" />
        <PendingReservations state={reservations} />
      </section>
    </div>
  );
}
