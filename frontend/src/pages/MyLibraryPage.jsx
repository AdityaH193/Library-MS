import { useSearchParams } from 'react-router-dom';
import { api } from '../lib/api';
import useApi from '../hooks/useApi';
import MyLoansPage from './MyLoansPage';
import ReservationsPage from './ReservationsPage';
import FinesPage from './FinesPage';
import { PageHeading, formatMoney } from '../components/ui/primitives';

/**
 * My Library: a member's loans, history, reservations and fines in one place.
 *
 * Data is fetched ONCE here and shared with the tab panels, so switching tabs
 * costs no request and a return in one tab updates the counts in all of them.
 * The active tab lives in the URL (?tab=), so old /app/loans-style links can
 * redirect straight to the right section.
 */

const TABS = [
  { key: 'borrowed', label: 'Currently borrowed' },
  { key: 'history', label: 'History' },
  { key: 'reservations', label: 'Reservations' },
  { key: 'fines', label: 'Fines' },
];

export default function MyLibraryPage() {
  const [params, setParams] = useSearchParams();
  const requested = params.get('tab');
  const tab = TABS.some((item) => item.key === requested) ? requested : 'borrowed';
  const setTab = (key) => setParams({ tab: key }, { replace: true });

  const loans = useApi((signal) => api.borrowings.mine(signal), []);
  const reservations = useApi((signal) => api.reservations.mine(signal), []);
  const outstanding = useApi((signal) => api.fines.outstanding(signal), []);

  const all = loans.data ?? [];
  const open = all.filter((loan) => !loan.returnDate);
  const overdue = open.filter((loan) => loan.daysOverdue > 0);
  const owed = Number(outstanding.data?.outstanding ?? 0);

  const counts = {
    borrowed: loans.data ? open.length : null,
    history: loans.data ? all.length - open.length : null,
    reservations: reservations.data
      ? reservations.data.filter((item) => item.status === 'PENDING').length
      : null,
    fines: owed > 0 ? formatMoney(owed) : null,
  };

  return (
    <div>
      <PageHeading
        eyebrow="My Library"
        title="Your shelf"
        description="What you have borrowed, what you are waiting for, and anything owed."
      />

      {overdue.length > 0 && (
        <div role="status"
             className="mb-8 flex flex-wrap items-center justify-between gap-3 rounded-md border
                        border-rust/30 border-l-2 border-l-rust bg-rust/[0.06] px-5 py-3.5">
          <p className="font-sans text-sm text-parchment">
            {overdue.length === 1 ? '1 book is overdue.' : `${overdue.length} books are overdue.`}{' '}
            <span className="text-mist">
              Fines grow each day until {overdue.length === 1 ? 'it is' : 'they are'} returned.
            </span>
          </p>
          {tab !== 'borrowed' && (
            <button type="button" className="btn-ghost py-1.5 text-xs" onClick={() => setTab('borrowed')}>
              View
            </button>
          )}
        </div>
      )}

      <nav aria-label="My Library sections"
           className="-mx-5 mb-8 overflow-x-auto border-b border-ink-border px-5 sm:mx-0 sm:px-0">
        <div className="flex gap-1">
          {TABS.map((item) => {
            const active = tab === item.key;
            return (
              <button
                key={item.key}
                type="button"
                onClick={() => setTab(item.key)}
                aria-current={active ? 'page' : undefined}
                className={`relative shrink-0 px-4 py-3 font-sans text-sm transition-colors
                            duration-400 ${active ? 'text-parchment' : 'text-mist hover:text-parchment'}`}
              >
                {item.label}
                {counts[item.key] != null && (
                  <span className={`ml-2 font-sans text-xs ${
                    item.key === 'fines' ? 'text-rust' : 'text-faint'
                  }`}>
                    {counts[item.key]}
                  </span>
                )}
                {active && <span aria-hidden="true" className="absolute inset-x-0 -bottom-px h-px bg-amber" />}
              </button>
            );
          })}
        </div>
      </nav>

      {tab === 'borrowed' && <MyLoansPage embedded view="open" source={loans} />}
      {tab === 'history' && <MyLoansPage embedded view="history" source={loans} />}
      {tab === 'reservations' && <ReservationsPage embedded source={reservations} />}
      {tab === 'fines' && <FinesPage embedded outstandingSource={outstanding} />}
    </div>
  );
}
