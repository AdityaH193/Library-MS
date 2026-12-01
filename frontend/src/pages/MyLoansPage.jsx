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
  formatDueLabel,
  formatMoney,
} from '../components/ui/primitives';

/**
 * A member's loans: what is out now, and everything returned.
 *
 * Return and renew are offered per loan, and the backend decides whether either
 * is permitted. This page does not pre-judge those rules - it shows the button,
 * surfaces the 409 message when a rule blocks it, and reloads. Duplicating rules
 * like "renewal limit is 2" or "overdue books cannot be renewed" in the UI would
 * mean two places to keep in step, and the UI copy would eventually be wrong.
 *
 * The one thing it does predict is the fine, because the backend already sends
 * `currentFine` - what the member would owe if they returned the book today.
 */
export default function MyLoansPage({ embedded = false, view, source }) {
  // Inside My Library the parent owns the request (`source`) and the tab (`view`).
  const own = useApi((signal) => api.borrowings.mine(signal), [], { skip: Boolean(source) });
  const { data, error, loading, reload } = source ?? own;
  const [notice, setNotice] = useState(null);
  const [ownTab, setTab] = useState('open');
  const tab = view ?? ownTab;

  const returnBook = useMutation((id) => api.borrowings.returnBook(id));
  const renew = useMutation((id) => api.borrowings.renew(id));

  const loans = data ?? [];
  const open = loans.filter((loan) => !loan.returnDate);
  const history = loans.filter((loan) => loan.returnDate);
  const shown = tab === 'open' ? open : history;

  const act = async (action, id, describe) => {
    const result = await action.run(id);
    setNotice(
      result.ok
        ? { tone: 'success', text: describe(result.data) }
        : { tone: 'error', text: result.error.message },
    );
    if (result.ok) reload();
  };

  return (
    <div>
      {!embedded && (
        <PageHeading
          eyebrow="Circulation"
          title="My loans"
          description="Books currently with you, and everything you have read through ALORA."
        />
      )}

      {notice && (
        <div role="status"
             className={`mb-7 rounded-lg border px-4 py-3 font-sans text-sm
                         animate-fade-up ${
               notice.tone === 'success'
                 ? 'border-sage/35 bg-sage/10 text-sage'
                 : 'border-rust/35 bg-rust/10 text-rust'
             }`}>
          {notice.text}
        </div>
      )}

      {/* Tabs (My Library supplies its own) */}
      {!embedded && (
      <div className="mb-7 flex gap-1 border-b border-ink-border">
        {[
          { key: 'open', label: `On loan (${open.length})` },
          { key: 'history', label: `History (${history.length})` },
        ].map((option) => (
          <button
            key={option.key}
            type="button"
            onClick={() => setTab(option.key)}
            className={`relative px-4 py-3 font-sans text-sm transition-colors
                        duration-400 ${
              tab === option.key ? 'text-amber' : 'text-mist hover:text-parchment'
            }`}
          >
            {option.label}
            {tab === option.key && (
              <span className="absolute inset-x-0 -bottom-px h-px bg-amber" />
            )}
          </button>
        ))}
      </div>
      )}

      {error ? (
        <ErrorState error={error} onRetry={reload} />
      ) : loading ? (
        <SkeletonRows rows={4} />
      ) : shown.length === 0 ? (
        <EmptyState
          title={tab === 'open' ? 'Nothing on loan' : 'No reading history yet'}
          description={
            tab === 'open'
              ? 'When you borrow a book it will appear here with its due date.'
              : 'Books you return will be kept here as your reading history.'
          }
          action={<Link to="/app/browse" className="btn-primary">Browse books</Link>}
        />
      ) : (
        <div className="space-y-4">
          {shown.map((loan) => (
            // Overdue loans get a terracotta edge: visible at a glance, not alarming.
            <article key={loan.id}
                     className={`card px-5 py-5 ${
                       !loan.returnDate && loan.daysOverdue > 0 ? 'border-l-2 border-l-rust' : ''
                     }`}>
              <div className="flex flex-wrap items-start justify-between gap-5">
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-3">
                    <Link to={`/app/books/${loan.bookId}`}
                          className="font-display text-lg text-parchment
                                     transition-colors duration-400
                                     hover:text-amber-bright">
                      {loan.bookTitle}
                    </Link>
                    <Badge status={loan.status} />
                  </div>
                  <p className="mt-1.5 font-sans text-xs text-faint">
                    {loan.authorName} · copy{' '}
                    <span className="font-mono">{loan.accessionNumber}</span>
                  </p>

                  <div className="mt-4 flex flex-wrap gap-x-7 gap-y-2 font-sans text-xs">
                    <span className="text-faint">
                      Borrowed <span className="text-mist">{formatDate(loan.borrowDate)}</span>
                    </span>
                    <span className="text-faint">
                      Due <span className="text-mist">{formatDate(loan.dueDate)}</span>
                    </span>
                    {loan.renewalCount > 0 && (
                      <span className="text-faint">
                        Renewed <span className="text-mist">{loan.renewalCount}×</span>
                      </span>
                    )}
                    <span className={loan.daysOverdue > 0 ? 'text-rust' : 'text-sage'}>
                      {formatDueLabel(loan.dueDate, loan.returnDate)}
                    </span>
                  </div>

                  {/* What it would cost to return today. Computed by the backend
                      from the configured rate, never guessed here. */}
                  {loan.currentFine != null && (
                    <p className="mt-3 font-sans text-xs text-rust">
                      {formatMoney(loan.currentFine)} would be charged if returned today.
                    </p>
                  )}

                  {/* The fine actually charged on return. */}
                  {loan.fine && (
                    <p className="mt-3 font-sans text-xs">
                      <span className="text-faint">Fine charged: </span>
                      <span className="text-parchment">{formatMoney(loan.fine.amount)}</span>
                      <Badge status={loan.fine.status} className="ml-2" />
                    </p>
                  )}
                </div>

                {!loan.returnDate && (
                  <div className="flex shrink-0 gap-2.5">
                    {/* The backend refuses to renew an overdue loan, and the API
                        tells us the loan is overdue - so the button is not offered.
                        Rules the API cannot reveal (renewal cap, a waiting
                        reservation) still surface as the backend's own message. */}
                    {loan.daysOverdue === 0 && (
                      <button type="button" className="btn-secondary text-xs"
                              disabled={renew.pending}
                              onClick={() => act(renew, loan.id,
                                (updated) => `Renewed. New due date ${formatDate(updated.dueDate)}.`)}>
                        Renew
                      </button>
                    )}
                    <button type="button" className="btn-primary text-xs"
                            disabled={returnBook.pending}
                            onClick={() => act(returnBook, loan.id, (updated) =>
                              updated.fine
                                ? `Returned. A fine of ${formatMoney(updated.fine.amount)} was charged.`
                                : 'Returned. Nothing to pay.')}>
                      Return
                    </button>
                  </div>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
