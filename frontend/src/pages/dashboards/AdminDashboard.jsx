import { Link } from 'react-router-dom';
import { api } from '../../lib/api';
import useApi from '../../hooks/useApi';
import useCategories from '../../hooks/useCategories';
import { useAuth } from '../../context/AuthContext';
import Greeting from '../../components/dashboard/Greeting';
import StatStrip from '../../components/dashboard/StatStrip';
import {
  OverdueLoans,
  PendingReservations,
  RecentBorrowings,
} from '../../components/dashboard/StaffTables';
import { ErrorState, SectionHeading, formatMoney } from '../../components/ui/primitives';

/**
 * The administrator's overview: people, collection, circulation and money, plus
 * entry points into every management area the backend lets an admin reach.
 */
export default function AdminDashboard() {
  const { user } = useAuth();

  const overview = useApi((signal) => api.analytics.overview(signal), []);
  const borrowings = useApi((signal) => api.borrowings.all(signal), []);
  const overdue = useApi((signal) => api.borrowings.overdue(signal), []);
  const reservations = useApi((signal) => api.reservations.all(signal), []);
  const categories = useCategories();

  const { catalog, users, borrowing, fines, reservations: holds } = overview.data ?? {};
  const loading = overview.loading && !overview.data;
  const needsAttention = (catalog?.lostCopies ?? 0) + (catalog?.damagedCopies ?? 0)
    + (catalog?.maintenanceCopies ?? 0);

  const areas = [
    {
      to: '/app/admin/users',
      label: 'Users',
      detail: users && `${users.totalUsers} accounts · ${users.suspendedUsers} suspended`,
    },
    {
      to: '/app/manage/books',
      label: 'Books',
      detail: catalog && `${catalog.totalBooks} titles · ${catalog.booksWithoutCopies} without copies`,
    },
    {
      to: '/app/manage/copies',
      label: 'Book copies',
      detail: catalog && `${catalog.totalCopies} copies · ${needsAttention} lost, damaged or in repair`,
    },
    {
      to: '/app/manage/circulation',
      label: 'Borrowing activity',
      detail: borrowing && `${borrowing.openBorrowings} open · ${borrowing.totalBorrowings} all time`,
    },
    {
      to: '/app/analytics',
      label: 'Analytics',
      detail: 'Trends, popular titles, fines',
    },
  ];

  return (
    <div>
      <Greeting eyebrow="Administrator" name={user?.firstName}>
        The whole library: people, collection, circulation and fines.
      </Greeting>

      {overview.error && (
        <div className="mb-10"><ErrorState error={overview.error} onRetry={overview.reload} /></div>
      )}

      <h2 className="sr-only">People and collection</h2>
      <StatStrip className="mb-4" items={[
        { label: 'Users', value: users?.totalUsers, hint: `${users?.activeUsers ?? '—'} active`, loading },
        { label: 'Members', value: users?.totalMembers, loading },
        {
          label: 'Librarians',
          value: users?.totalLibrarians,
          hint: users && `${users.totalAdmins} admin${users.totalAdmins === 1 ? '' : 's'}`,
          loading,
        },
        { label: 'Books', value: catalog?.totalBooks, loading },
        { label: 'Copies', value: catalog?.totalCopies, hint: `${catalog?.availableCopies ?? '—'} available`, loading },
      ]} />
      <h2 className="sr-only">Circulation and fines</h2>
      <StatStrip items={[
        {
          label: 'Open loans',
          value: borrowing?.openBorrowings,
          hint: 'Includes overdue',
          loading,
        },
        {
          label: 'Overdue loans',
          value: borrowing?.overdueBorrowings,
          tone: borrowing?.overdueBorrowings > 0 ? 'danger' : undefined,
          loading,
        },
        {
          label: 'Outstanding fines',
          value: fines && formatMoney(fines.outstandingAmount),
          hint: fines && `${fines.unpaidCount} unpaid`,
          tone: Number(fines?.outstandingAmount ?? 0) > 0 ? 'danger' : undefined,
          loading,
        },
        {
          label: 'Reservations',
          value: holds?.pendingReservations,
          hint: 'Waiting',
          loading,
        },
      ]} />

      {/* ---- Management areas ---- */}
      <section className="mb-14">
        <SectionHeading title="Manage" />
        <ul className="divide-y divide-ink-border/60 border-y border-ink-border/60">
          {areas.map((area) => (
            <li key={area.to}>
              <Link to={area.to}
                    className="group flex items-center justify-between gap-4 py-4 transition-colors
                               duration-400 hover:bg-ink-soft sm:px-2">
                <span className="min-w-0">
                  <span className="block font-display text-lg text-parchment">{area.label}</span>
                  <span className="mt-0.5 block truncate font-sans text-xs text-faint">
                    {area.detail ?? ' '}
                  </span>
                </span>
                <span aria-hidden="true"
                      className="shrink-0 text-faint transition-transform duration-400
                                 group-hover:translate-x-0.5 group-hover:text-amber">→</span>
              </Link>
            </li>
          ))}
        </ul>
      </section>

      {/* ---- Categories (read-only: the API has no category management) ---- */}
      <section className="mb-14">
        <SectionHeading title="Categories" />
        {(categories.data ?? []).length === 0 ? (
          <p className="font-sans text-sm text-faint">
            {categories.loading ? 'Loading…' : 'No categories in the catalogue.'}
          </p>
        ) : (
          <>
            <ul className="flex flex-wrap gap-2.5">
              {categories.data.map((category) => (
                <li key={category.name}>
                  <Link to={`/app/browse?category=${encodeURIComponent(category.name)}`}
                        className="inline-flex items-baseline gap-2 rounded-full border border-ink-border
                                   px-4 py-2 font-sans text-sm text-mist transition-colors duration-400
                                   hover:border-amber-deep/60 hover:text-parchment">
                    {category.name}
                    <span className="text-xs text-faint">{category.count}</span>
                  </Link>
                </li>
              ))}
            </ul>
            <p className="mt-3 font-sans text-xs text-faint">
              Title counts per category. Categories are read-only here; ALORA has no
              category management yet.
            </p>
          </>
        )}
      </section>

      <section className="mb-14">
        <SectionHeading title="Overdue loans" />
        <OverdueLoans state={overdue} limit={6} />
      </section>

      <section className="mb-14">
        <SectionHeading title="Recent borrowings" />
        <RecentBorrowings state={borrowings} limit={6} />
      </section>

      <section>
        <SectionHeading title="Active reservations" />
        <PendingReservations state={reservations} limit={6} />
      </section>
    </div>
  );
}
