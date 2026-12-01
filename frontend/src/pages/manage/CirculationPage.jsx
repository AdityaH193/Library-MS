import { useMemo, useState } from 'react';
import { api } from '../../lib/api';
import useApi, { useMutation } from '../../hooks/useApi';
import {
  Badge,
  EmptyState,
  ErrorState,
  PageHeading,
  SkeletonRows,
  StatCard,
  formatDate,
  formatMoney,
} from '../../components/ui/primitives';

/**
 * The circulation desk. Librarian and admin.
 *
 * Combines the three things a librarian does repeatedly: issue a book to a
 * member, process returns and renewals, and settle fines. Splitting these across
 * three screens would mean constant navigation during a queue at the desk.
 *
 * Issuing to another member is a staff-only capability - the backend accepts a
 * userId on POST /api/borrowings only from a librarian or admin, and rejects it
 * with 403 for a member passing someone else's id.
 */
export default function CirculationPage() {
  const [tab, setTab] = useState('overdue');
  const [notice, setNotice] = useState(null);

  const overdue = useApi((signal) => api.borrowings.overdue(signal), []);
  const all = useApi((signal) => api.borrowings.all(signal), []);
  const fines = useApi((signal) => api.fines.all(signal), []);

  const returnBook = useMutation((id) => api.borrowings.returnBook(id));
  const renew = useMutation((id) => api.borrowings.renew(id));
  const pay = useMutation((id) => api.fines.pay(id));
  const waive = useMutation((id) => api.fines.waive(id));

  const loans = all.data ?? [];
  const open = useMemo(() => loans.filter((loan) => !loan.returnDate), [loans]);
  const unpaidFines = (fines.data ?? []).filter((fine) => fine.status === 'UNPAID');

  const reloadAll = () => {
    overdue.reload();
    all.reload();
    fines.reload();
  };

  const act = async (action, id, describe) => {
    const result = await action.run(id);
    setNotice(
      result.ok
        ? { tone: 'success', text: describe(result.data) }
        : { tone: 'error', text: result.error.message },
    );
    if (result.ok) reloadAll();
  };

  const tabs = [
    { key: 'overdue', label: `Overdue (${(overdue.data ?? []).length})` },
    { key: 'open', label: `On loan (${open.length})` },
    { key: 'fines', label: `Unpaid fines (${unpaidFines.length})` },
    { key: 'issue', label: 'Issue a book' },
  ];

  return (
    <div>
      <PageHeading
        eyebrow="Staff"
        title="Circulation desk"
        description="Issue, return, renew and settle — the daily work of the library."
      />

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

      <div className="mb-8 grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatCard label="Open loans" value={open.length} tone="amber" icon="◫" />
        <StatCard label="Overdue" value={(overdue.data ?? []).length}
                  tone={(overdue.data ?? []).length > 0 ? 'danger' : 'success'} icon="◷" />
        <StatCard label="Unpaid fines" value={unpaidFines.length} tone="danger" icon="◇" />
        <StatCard
          label="Owed"
          value={formatMoney(unpaidFines.reduce((sum, f) => sum + Number(f.amount), 0))}
          tone="danger"
        />
      </div>

      <div className="mb-7 flex flex-wrap gap-1 border-b border-ink-border">
        {tabs.map((option) => (
          <button key={option.key} type="button" onClick={() => setTab(option.key)}
                  className={`relative px-4 py-3 font-sans text-sm transition-colors
                              duration-400 ${
                    tab === option.key ? 'text-amber' : 'text-mist hover:text-parchment'
                  }`}>
            {option.label}
            {tab === option.key && (
              <span className="absolute inset-x-0 -bottom-px h-px bg-amber" />
            )}
          </button>
        ))}
      </div>

      {tab === 'issue' && <IssueForm onIssued={(text) => {
        setNotice({ tone: 'success', text });
        reloadAll();
      }} />}

      {(tab === 'overdue' || tab === 'open') && (() => {
        const source = tab === 'overdue' ? overdue : all;
        const rows = tab === 'overdue' ? (overdue.data ?? []) : open;

        if (source.error) return <ErrorState error={source.error} onRetry={source.reload} />;
        if (source.loading) return <SkeletonRows rows={5} />;
        if (rows.length === 0) {
          return (
            <EmptyState
              icon="◉"
              title={tab === 'overdue' ? 'Nothing overdue' : 'Nothing on loan'}
              description={tab === 'overdue'
                ? 'Every book is within its loan period.'
                : 'Every copy is on the shelf.'}
            />
          );
        }

        return (
          <div className="table-shell overflow-x-auto">
            <table className="w-full min-w-[56rem]">
              <thead>
                <tr>
                  <th className="th">Book</th>
                  <th className="th">Member</th>
                  <th className="th">Borrowed</th>
                  <th className="th">Due</th>
                  <th className="th">Status</th>
                  <th className="th" />
                </tr>
              </thead>
              <tbody>
                {rows.map((loan) => (
                  <tr key={loan.id}>
                    <td className="td">
                      <span className="font-display text-base">{loan.bookTitle}</span>
                      <span className="mt-0.5 block font-mono text-[0.66rem] text-faint">
                        {loan.accessionNumber}
                      </span>
                    </td>
                    <td className="td">
                      <span className="text-parchment/90">{loan.userName}</span>
                      <span className="mt-0.5 block font-sans text-[0.66rem] text-faint">
                        {loan.userEmail}
                      </span>
                    </td>
                    <td className="td text-mist">{formatDate(loan.borrowDate)}</td>
                    <td className="td">
                      <span className={loan.daysOverdue > 0 ? 'text-rust' : 'text-mist'}>
                        {formatDate(loan.dueDate)}
                      </span>
                      {loan.daysOverdue > 0 && (
                        <span className="mt-0.5 block font-sans text-[0.66rem] text-rust">
                          {loan.daysOverdue} days · {formatMoney(loan.currentFine)} accrued
                        </span>
                      )}
                    </td>
                    <td className="td">
                      <Badge status={loan.status} />
                      {loan.renewalCount > 0 && (
                        <span className="mt-1 block font-sans text-[0.66rem] text-faint">
                          renewed {loan.renewalCount}×
                        </span>
                      )}
                    </td>
                    <td className="td">
                      <div className="flex justify-end gap-2">
                        {/* The backend refuses to renew an overdue loan, so don't offer it. */}
                        {!(loan.daysOverdue > 0) && (
                          <button type="button" className="btn-secondary px-3 py-1.5 text-xs"
                                  disabled={renew.pending}
                                  onClick={() => act(renew, loan.id, (updated) =>
                                    `Renewed — now due ${formatDate(updated.dueDate)}.`)}>
                            Renew
                          </button>
                        )}
                        <button type="button" className="btn-primary px-3 py-1.5 text-xs"
                                disabled={returnBook.pending}
                                onClick={() => act(returnBook, loan.id, (updated) =>
                                  updated.fine
                                    ? `Returned — fine of ${formatMoney(updated.fine.amount)} charged.`
                                    : 'Returned — nothing to pay.')}>
                          Return
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        );
      })()}

      {tab === 'fines' && (
        fines.error ? <ErrorState error={fines.error} onRetry={fines.reload} />
        : fines.loading ? <SkeletonRows rows={4} />
        : unpaidFines.length === 0 ? (
          <EmptyState icon="◉" title="No unpaid fines"
                      description="Every charge has been settled or waived." />
        ) : (
          <div className="table-shell overflow-x-auto">
            <table className="w-full min-w-[50rem]">
              <thead>
                <tr>
                  <th className="th">Member</th>
                  <th className="th">Book</th>
                  <th className="th">Reason</th>
                  <th className="th">Amount</th>
                  <th className="th" />
                </tr>
              </thead>
              <tbody>
                {unpaidFines.map((fine) => (
                  <tr key={fine.id}>
                    <td className="td">
                      <span className="text-parchment/90">{fine.userName}</span>
                      <span className="mt-0.5 block font-sans text-[0.66rem] text-faint">
                        {fine.userEmail}
                      </span>
                    </td>
                    <td className="td">{fine.bookTitle}</td>
                    <td className="td text-mist">{fine.reason}</td>
                    <td className="td text-rust">{formatMoney(fine.amount)}</td>
                    <td className="td">
                      <div className="flex justify-end gap-2">
                        {/* Waiving keeps an audit trail rather than deleting the
                            row, which is why it is a status change. */}
                        <button type="button" className="btn-secondary px-3 py-1.5 text-xs"
                                disabled={waive.pending}
                                onClick={() => act(waive, fine.id, () => 'Fine waived.')}>
                          Waive
                        </button>
                        <button type="button" className="btn-primary px-3 py-1.5 text-xs"
                                disabled={pay.pending}
                                onClick={() => act(pay, fine.id, () => 'Fine marked as paid.')}>
                          Mark paid
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
      )}
    </div>
  );
}

/**
 * Issue a book to a member at the desk.
 *
 * Takes a BOOK id and a member id. The librarian does not choose a copy - the
 * backend selects an available one under a row lock, which is what prevents two
 * desks issuing the same physical object.
 */
function IssueForm({ onIssued }) {
  const [form, setForm] = useState({ bookId: '', userId: '' });
  const [error, setError] = useState(null);
  const issue = useMutation(({ bookId, userId }) =>
    api.borrowings.borrow(Number(bookId), Number(userId)));

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError(null);
    const result = await issue.run(form);
    if (result.ok) {
      onIssued(
        `Issued copy ${result.data.accessionNumber} of "${result.data.bookTitle}" ` +
        `to ${result.data.userName} — due ${formatDate(result.data.dueDate)}.`,
      );
      setForm({ bookId: '', userId: '' });
    } else {
      setError(result.error.message);
    }
  };

  return (
    <div className="card max-w-2xl px-6 py-7">
      <h2 className="mb-2 font-display text-xl text-parchment">Issue a book</h2>
      <p className="mb-6 font-sans text-xs leading-relaxed text-faint">
        Enter the book and the member. ALORA picks an available copy itself — under
        a database row lock, so two desks can never issue the same physical object.
      </p>

      {error && (
        <div role="alert"
             className="mb-5 rounded-lg border border-rust/35 bg-rust/10 px-4 py-3
                        font-sans text-sm text-rust">
          {error}
        </div>
      )}

      <form onSubmit={handleSubmit} className="grid grid-cols-1 gap-5 sm:grid-cols-2"
            noValidate>
        <div>
          <label htmlFor="i-book" className="field-label">Book ID</label>
          <input id="i-book" type="number" className="field" value={form.bookId}
                 onChange={(e) => setForm((f) => ({ ...f, bookId: e.target.value }))}
                 required />
        </div>
        <div>
          <label htmlFor="i-user" className="field-label">Member ID</label>
          <input id="i-user" type="number" className="field" value={form.userId}
                 onChange={(e) => setForm((f) => ({ ...f, userId: e.target.value }))}
                 required />
        </div>
        <div className="sm:col-span-2">
          <button type="submit" className="btn-primary" disabled={issue.pending}>
            {issue.pending ? 'Issuing…' : 'Issue book'}
          </button>
        </div>
      </form>
    </div>
  );
}
