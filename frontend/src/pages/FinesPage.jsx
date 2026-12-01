import { api } from '../lib/api';
import useApi from '../hooks/useApi';
import {
  Badge,
  EmptyState,
  ErrorState,
  PageHeading,
  SkeletonRows,
  StatCard,
  formatDate,
  formatMoney,
} from '../components/ui/primitives';

/**
 * A member's fines.
 *
 * Read-only by design. There is no pay button here because the backend restricts
 * settling a fine to staff - a member marking their own fine paid would be the
 * obvious hole. Money changes hands at the desk and a librarian records it, so
 * this page says that rather than offering an action that would return 403.
 */
export default function FinesPage({ embedded = false, outstandingSource }) {
  const fines = useApi((signal) => api.fines.mine(signal), []);
  // Inside My Library the parent already holds the outstanding total.
  const ownOutstanding = useApi((signal) => api.fines.outstanding(signal), [],
    { skip: Boolean(outstandingSource) });
  const outstanding = outstandingSource ?? ownOutstanding;

  const rows = fines.data ?? [];
  const unpaid = rows.filter((fine) => fine.status === 'UNPAID');
  const settled = rows.filter((fine) => fine.status !== 'UNPAID');

  return (
    <div>
      {!embedded && (
        <PageHeading
          eyebrow="Account"
          title="My fines"
          description="Charges raised when a book comes back after its due date."
        />
      )}

      <div className="mb-10 grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatCard
          label="Outstanding"
          value={formatMoney(outstanding.data?.outstanding)}
          tone={Number(outstanding.data?.outstanding ?? 0) > 0 ? 'danger' : 'success'}
          hint="Owed now"
          icon="◇"
        />
        <StatCard label="Unpaid" value={unpaid.length} hint="Charges to settle" />
        <StatCard label="Settled" value={settled.length} tone="success"
                  hint="Paid or waived" />
        <StatCard label="Total charges" value={rows.length} hint="All time" />
      </div>

      {fines.error ? (
        <ErrorState error={fines.error} onRetry={fines.reload} />
      ) : fines.loading ? (
        <SkeletonRows rows={3} />
      ) : rows.length === 0 ? (
        <EmptyState
          icon="◉"
          title="No fines"
          description="Every book you have borrowed came back on time."
        />
      ) : (
        <>
          <div className="table-shell overflow-x-auto">
            <table className="w-full min-w-[44rem]">
              <thead>
                <tr>
                  <th className="th">Book</th>
                  <th className="th">Reason</th>
                  <th className="th">Due / returned</th>
                  <th className="th">Amount</th>
                  <th className="th">Status</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((fine) => (
                  <tr key={fine.id}>
                    <td className="td">
                      <span className="font-display text-base">{fine.bookTitle}</span>
                      <span className="mt-0.5 block font-mono text-[0.68rem] text-faint">
                        {fine.accessionNumber}
                      </span>
                    </td>
                    <td className="td text-mist">{fine.reason}</td>
                    <td className="td text-mist">
                      {formatDate(fine.borrowingDueDate)} &rarr;{' '}
                      {formatDate(fine.borrowingReturnDate)}
                    </td>
                    <td className="td">
                      <span className={
                        fine.status === 'UNPAID' ? 'text-rust' : 'text-parchment'
                      }>
                        {formatMoney(fine.amount)}
                      </span>
                    </td>
                    <td className="td">
                      <Badge status={fine.status} />
                      {fine.paidDate && (
                        <span className="mt-1 block font-sans text-[0.66rem] text-faint">
                          {formatDate(fine.paidDate)}
                        </span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {unpaid.length > 0 && (
            <p className="mt-6 font-sans text-xs leading-relaxed text-faint">
              Fines are settled at the library desk. A librarian records the
              payment, which is why there is no payment button here.
            </p>
          )}
        </>
      )}
    </div>
  );
}
