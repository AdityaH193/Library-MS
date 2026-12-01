import { api } from '../lib/api';
import useApi from '../hooks/useApi';
import StatStrip from '../components/dashboard/StatStrip';
import {
  ErrorState,
  PageHeading,
  SectionHeading,
  SkeletonRows,
  formatMoney,
} from '../components/ui/primitives';

/**
 * Library analytics. Librarian and admin.
 *
 * Every figure comes from a MySQL aggregate - the backend does the COUNT, SUM
 * and GROUP BY and sends only totals, so this page never receives a list of
 * borrowings to tally in the browser.
 *
 * Charts are plain divs rather than a charting library: for a column chart and
 * two bar lists, a dependency would outweigh the rest of the page.
 */
export default function AnalyticsPage() {
  const overview = useApi((signal) => api.analytics.overview(signal), []);
  const popularBooks = useApi((signal) => api.analytics.popularBooks(8, signal), []);
  const popularCategories = useApi((signal) => api.analytics.popularCategories(8, signal), []);
  const trend = useApi((signal) => api.analytics.borrowingTrend(12, signal), []);
  const model = useApi((signal) => api.recommendations.model(signal), []);

  if (overview.error) {
    return (
      <div>
        <PageHeading eyebrow="Staff" title="Analytics" />
        <ErrorState error={overview.error} onRetry={overview.reload} />
      </div>
    );
  }

  const { catalog, users, borrowing, fines, reservations } = overview.data ?? {};
  const loading = overview.loading && !overview.data;
  const danger = (value) => (value > 0 ? 'danger' : undefined);

  return (
    <div>
      <PageHeading
        eyebrow="Staff"
        title="Library analytics"
        description="Catalogue, membership, circulation and fines — computed in the database."
      />

      {/* ---- Catalogue ---- */}
      <section className="mb-14">
        <SectionHeading title="Catalogue" />
        <StatStrip className="mb-4" items={[
          { label: 'Titles', value: catalog?.totalBooks, hint: 'Bibliographic records', loading },
          { label: 'Physical copies', value: catalog?.totalCopies, hint: 'Objects on shelves', loading },
          { label: 'Authors', value: catalog?.totalAuthors, loading },
          { label: 'Categories', value: catalog?.totalCategories, loading },
        ]} />
        <StatStrip className="" items={[
          { label: 'Available', value: catalog?.availableCopies, loading },
          { label: 'On loan', value: catalog?.borrowedCopies, loading },
          { label: 'Maintenance', value: catalog?.maintenanceCopies, loading },
          { label: 'Damaged', value: catalog?.damagedCopies, tone: danger(catalog?.damagedCopies), loading },
          { label: 'Lost', value: catalog?.lostCopies, tone: danger(catalog?.lostCopies), loading },
        ]} />

        {/* Titles with no copies are real and searchable but not borrowable, and
            an inner join would have silently dropped them from these figures. */}
        {catalog?.booksWithoutCopies > 0 && (
          <p className="mt-4 font-sans text-xs leading-relaxed text-faint">
            <span className="text-parchment">{catalog.booksWithoutCopies}</span>{' '}
            {catalog.booksWithoutCopies === 1 ? 'title is' : 'titles are'} catalogued but not held -
            searchable, but with no physical copy to borrow.
          </p>
        )}
      </section>

      {/* ---- Circulation ---- */}
      <section className="mb-14">
        <SectionHeading title="Circulation" />
        <StatStrip className="" items={[
          { label: 'All loans', value: borrowing?.totalBorrowings, loading },
          { label: 'Open', value: borrowing?.openBorrowings, hint: 'Includes overdue', loading },
          { label: 'Returned', value: borrowing?.returnedBorrowings, loading },
          {
            label: 'Overdue',
            value: borrowing?.overdueBorrowings,
            tone: danger(borrowing?.overdueBorrowings),
            hint: 'Computed from today',
            loading,
          },
          { label: 'Reservations', value: reservations?.pendingReservations, hint: 'Currently waiting', loading },
        ]} />
      </section>

      {/* ---- Trend ---- */}
      <section className="mb-14">
        <SectionHeading title="Borrowing by month" />
        {trend.error ? (
          <ErrorState error={trend.error} onRetry={trend.reload} />
        ) : trend.loading && !trend.data ? (
          <SkeletonRows rows={2} />
        ) : (trend.data ?? []).length === 0 ? (
          <p className="rounded-md border border-ink-border px-5 py-8 text-center font-sans text-sm text-faint">
            No borrowing activity recorded yet.
          </p>
        ) : (
          <TrendChart rows={trend.data} />
        )}
      </section>

      {/* ---- Popularity ---- */}
      <div className="mb-14 grid grid-cols-1 gap-10 lg:grid-cols-2">
        <section>
          <SectionHeading title="Most borrowed titles" />
          {popularBooks.error ? (
            <ErrorState error={popularBooks.error} onRetry={popularBooks.reload} />
          ) : popularBooks.loading && !popularBooks.data ? <SkeletonRows rows={5} /> : (
            <BarList
              rows={(popularBooks.data ?? []).map((book) => ({
                key: book.bookId,
                label: book.title,
                sub: `${book.authorName} · ${book.categoryName}`,
                value: book.borrowCount,
                note: `${book.availableCopies} available`,
              }))}
            />
          )}
        </section>

        <section>
          <SectionHeading title="Popular categories" />
          {popularCategories.error ? (
            <ErrorState error={popularCategories.error} onRetry={popularCategories.reload} />
          ) : popularCategories.loading && !popularCategories.data ? <SkeletonRows rows={5} /> : (
            <BarList
              tone="walnut"
              rows={(popularCategories.data ?? []).map((category) => ({
                key: category.categoryId,
                label: category.categoryName,
                // Borrows against catalogue size: 40 borrows across 20 titles is
                // a different phenomenon from 40 of one title.
                sub: `${category.bookCount} title${category.bookCount === 1 ? '' : 's'} in catalogue`,
                value: category.borrowCount,
              }))}
            />
          )}
        </section>
      </div>

      {/* ---- Fines ---- */}
      <section className="mb-14">
        <SectionHeading title="Fines" />
        <StatStrip className="" items={[
          {
            label: 'Outstanding',
            value: fines && formatMoney(fines.outstandingAmount),
            tone: danger(Number(fines?.outstandingAmount ?? 0)),
            hint: fines && `${fines.unpaidCount} unpaid`,
            loading,
          },
          { label: 'Collected', value: fines && formatMoney(fines.paidAmount), hint: fines && `${fines.paidCount} paid`, loading },
          { label: 'Waived', value: fines && formatMoney(fines.waivedAmount), hint: fines && `${fines.waivedCount} waived`, loading },
          { label: 'Total charged', value: fines && formatMoney(fines.totalAmount), hint: fines && `${fines.totalFines} charges`, loading },
        ]} />
      </section>

      {/* ---- Membership ---- */}
      <section className="mb-14">
        <SectionHeading title="Membership" />
        <StatStrip className="" items={[
          { label: 'Users', value: users?.totalUsers, hint: users && `${users.activeUsers} active`, loading },
          { label: 'Members', value: users?.totalMembers, loading },
          { label: 'Librarians', value: users?.totalLibrarians, loading },
          { label: 'Admins', value: users?.totalAdmins, loading },
          { label: 'Suspended', value: users?.suspendedUsers, tone: danger(users?.suspendedUsers), loading },
        ]} />
        {/* Roles are many-to-many, so role counts can sum past the user total. */}
        <p className="mt-4 font-sans text-xs leading-relaxed text-faint">
          Role counts can exceed the user total: an administrator also holds the member role and is
          counted in each.
        </p>
      </section>

      {/* ---- Recommendation engine ---- */}
      {model.data && (
        <section>
          <SectionHeading title="Recommendation engine" />
          <StatStrip className="" items={[
            { label: 'Documents indexed', value: model.data.documents, hint: 'Titles in the TF-IDF model' },
            { label: 'Vocabulary', value: model.data.vocabularySize, hint: 'Distinct terms' },
            {
              label: 'Model built',
              value: new Date(model.data.builtAtEpochMilli)
                .toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' }),
              hint: 'Rebuilt when the catalogue changes',
            },
          ]} />
          <p className="mt-4 font-sans text-xs leading-relaxed text-faint">
            Content-based recommendations using TF-IDF and cosine similarity, rebuilt automatically
            whenever a title is added, edited or removed.
          </p>
        </section>
      )}
    </div>
  );
}

/**
 * Monthly borrowing as columns. Months with no activity produce no row from the
 * backend, so gaps are real gaps and no zeroes are invented.
 */
function TrendChart({ rows }) {
  const max = Math.max(...rows.map((row) => row.borrowCount), 1);

  return (
    <figure className="rounded-md border border-ink-border px-6 py-6">
      {/* items-stretch gives each column a definite height, which is what lets
          the bars' percentage heights resolve. */}
      <div className="flex h-52 items-stretch gap-3" role="img"
           aria-label={rows.map((row) => `${row.month}: ${row.borrowCount} borrowings`).join('; ')}>
        {rows.map((row) => {
          const height = (row.borrowCount / max) * 100;
          const latePortion = row.borrowCount ? (row.returnedLateCount / row.borrowCount) * 100 : 0;
          return (
            <div key={row.month} className="flex min-w-0 flex-1 flex-col items-center gap-2">
              <span className="font-sans text-[0.68rem] text-mist">{row.borrowCount}</span>
              <div className="flex w-full max-w-[3.5rem] flex-1 items-end">
                <div
                  className="relative w-full overflow-hidden rounded-t-sm bg-amber/75"
                  style={{ height: `${Math.max(height, 2)}%` }}
                  title={`${row.month}: ${row.borrowCount} borrowings, ${row.returnedLateCount} returned late`}
                >
                  {latePortion > 0 && (
                    <div className="absolute bottom-0 w-full bg-rust" style={{ height: `${latePortion}%` }} />
                  )}
                </div>
              </div>
              <span className="font-sans text-[0.64rem] text-faint">{row.month}</span>
            </div>
          );
        })}
      </div>
      <figcaption className="mt-5 flex flex-wrap items-center gap-5 border-t border-ink-border/60 pt-4">
        <Legend colour="bg-amber/75" label="Borrowings" />
        <Legend colour="bg-rust" label="Returned late" />
        <span className="ml-auto font-sans text-[0.66rem] text-faint">Months with no activity are omitted</span>
      </figcaption>
    </figure>
  );
}

function Legend({ colour, label }) {
  return (
    <span className="flex items-center gap-2 font-sans text-[0.68rem] text-mist">
      <span className={`h-2.5 w-2.5 rounded-sm ${colour}`} />
      {label}
    </span>
  );
}

/** Horizontal bars: proportion at a glance, exact count alongside. */
function BarList({ rows, tone = 'cream' }) {
  if (rows.length === 0) {
    return (
      <p className="rounded-md border border-ink-border px-5 py-8 text-center font-sans text-sm text-faint">
        Nothing borrowed yet.
      </p>
    );
  }
  const max = Math.max(...rows.map((row) => row.value), 1);
  const fill = tone === 'walnut' ? 'bg-walnut-light' : 'bg-amber/75';

  return (
    <ol className="divide-y divide-ink-border/60 border-y border-ink-border/60">
      {rows.map((row) => (
        <li key={row.key} className="py-3.5">
          <div className="mb-2 flex items-baseline justify-between gap-4">
            <span className="min-w-0 truncate font-display text-base text-parchment">{row.label}</span>
            <span className="shrink-0 font-sans text-xs text-mist">{row.value}</span>
          </div>
          <div className="h-1 overflow-hidden rounded-full bg-ink-raised">
            <div className={`h-full rounded-full ${fill}`} style={{ width: `${(row.value / max) * 100}%` }} />
          </div>
          {(row.sub || row.note) && (
            <div className="mt-2 flex justify-between gap-4">
              <span className="truncate font-sans text-[0.66rem] text-faint">{row.sub}</span>
              {row.note && <span className="shrink-0 font-sans text-[0.66rem] text-faint">{row.note}</span>}
            </div>
          )}
        </li>
      ))}
    </ol>
  );
}
