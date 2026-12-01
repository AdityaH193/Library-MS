import { useState } from 'react';
import { api } from '../../lib/api';
import useApi, { useMutation } from '../../hooks/useApi';
import {
  Badge,
  EmptyState,
  ErrorState,
  PageHeading,
  SkeletonRows,
  StatCard,
} from '../../components/ui/primitives';

/**
 * Physical inventory. Librarian and admin.
 *
 * The counterpart to the catalogue screen: this manages OBJECTS the library
 * owns, each with an accession number stamped inside its cover.
 *
 * Two backend rules shape this page, and both protect the same invariant - a
 * copy's status must never contradict whether a loan actually holds it:
 *
 *   BORROWED cannot be set by hand. It belongs to the borrowing transaction,
 *   so it is absent from the status menu below rather than offered and rejected.
 *
 *   A copy on loan cannot change status at all. The backend returns 409 with an
 *   explanation, which this page surfaces verbatim instead of guessing.
 *
 * Deletion is narrow on purpose: only a copy that has never been lent can be
 * removed, because the borrowings referencing it are the library's audit trail.
 * Withdrawing a copy with history means setting MAINTENANCE, DAMAGED or LOST.
 */

/** BORROWED is deliberately not here - see the note above. */
const SETTABLE_STATUSES = ['AVAILABLE', 'MAINTENANCE', 'DAMAGED', 'LOST'];

export default function ManageCopiesPage() {
  const [bookFilter, setBookFilter] = useState('');
  const [notice, setNotice] = useState(null);
  const [adding, setAdding] = useState(false);

  const copies = useApi(
    (signal) => api.copies.list(bookFilter || undefined, signal),
    [bookFilter],
  );

  const setStatus = useMutation(({ id, status }) => api.copies.setStatus(id, status));
  const remove = useMutation((id) => api.copies.remove(id));

  const rows = copies.data ?? [];
  const byStatus = rows.reduce((totals, copy) => {
    totals[copy.status] = (totals[copy.status] ?? 0) + 1;
    return totals;
  }, {});

  const changeStatus = async (copy, status) => {
    const result = await setStatus.run({ id: copy.id, status });
    setNotice(
      result.ok
        ? { tone: 'success', text: `${copy.accessionNumber} is now ${status}.` }
        // The backend's message explains exactly which rule blocked it, so it
        // is shown as written rather than replaced with something vaguer.
        : { tone: 'error', text: result.error.message },
    );
    if (result.ok) copies.reload();
  };

  const handleRemove = async (copy) => {
    const result = await remove.run(copy.id);
    setNotice(
      result.ok
        ? { tone: 'success', text: `Removed copy ${copy.accessionNumber}.` }
        : { tone: 'error', text: result.error.message },
    );
    if (result.ok) copies.reload();
  };

  return (
    <div>
      <PageHeading
        eyebrow="Staff"
        title="Physical copies"
        description="Every object the library owns. Accession numbers identify a specific copy; an ISBN identifies the edition."
        action={
          <button type="button" className="btn-primary" onClick={() => setAdding((open) => !open)}>
            {adding ? 'Close' : 'Add copy'}
          </button>
        }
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

      {adding && (
        <AddCopyForm
          onClose={() => setAdding(false)}
          onAdded={(message) => {
            setAdding(false);
            setNotice({ tone: 'success', text: message });
            copies.reload();
          }}
        />
      )}

      <div className="mb-8 grid grid-cols-2 gap-4 lg:grid-cols-5">
        <StatCard label="Total" value={rows.length} icon="◫" />
        <StatCard label="Available" value={byStatus.AVAILABLE ?? 0} tone="success" />
        <StatCard label="On loan" value={byStatus.BORROWED ?? 0} tone="amber" />
        <StatCard label="Maintenance" value={byStatus.MAINTENANCE ?? 0} tone="lavender" />
        <StatCard label="Damaged / lost"
                  value={(byStatus.DAMAGED ?? 0) + (byStatus.LOST ?? 0)} tone="danger" />
      </div>

      <div className="card mb-7 px-5 py-4">
        <label htmlFor="copy-book" className="field-label">Filter by book ID</label>
        <input id="copy-book" type="number" className="field max-w-xs" value={bookFilter}
               onChange={(event) => setBookFilter(event.target.value)}
               placeholder="All books" />
      </div>

      {copies.error ? (
        <ErrorState error={copies.error} onRetry={copies.reload} />
      ) : copies.loading ? (
        <SkeletonRows rows={6} />
      ) : rows.length === 0 ? (
        <EmptyState title="No copies"
                    description="Add a physical copy to start lending this title." />
      ) : (
        <div className="table-shell overflow-x-auto">
          <table className="w-full min-w-[50rem]">
            <thead>
              <tr>
                <th className="th">Accession</th>
                <th className="th">Book</th>
                <th className="th">Status</th>
                <th className="th">Change status</th>
                <th className="th" />
              </tr>
            </thead>
            <tbody>
              {rows.map((copy) => (
                <tr key={copy.id}>
                  <td className="td font-mono text-xs">{copy.accessionNumber}</td>
                  <td className="td">
                    <span className="font-display text-base">{copy.bookTitle}</span>
                    <span className="mt-0.5 block font-mono text-[0.66rem] text-faint">
                      {copy.bookIsbn}
                    </span>
                  </td>
                  <td className="td"><Badge status={copy.status} /></td>
                  <td className="td">
                    <select
                      className="field py-1.5 text-xs"
                      value=""
                      disabled={setStatus.pending || copy.status === 'BORROWED'}
                      onChange={(event) => {
                        if (event.target.value) changeStatus(copy, event.target.value);
                      }}
                      aria-label={`Change status of ${copy.accessionNumber}`}
                    >
                      <option value="">
                        {copy.status === 'BORROWED' ? 'On loan — return first' : 'Set to…'}
                      </option>
                      {SETTABLE_STATUSES
                        .filter((status) => status !== copy.status)
                        .map((status) => (
                          <option key={status} value={status}>{status}</option>
                        ))}
                    </select>
                  </td>
                  <td className="td">
                    <button type="button" className="btn-danger px-3 py-1.5 text-xs"
                            disabled={remove.pending || copy.status === 'BORROWED'}
                            onClick={() => handleRemove(copy)}>
                      Delete
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <p className="mt-6 font-sans text-xs leading-relaxed text-faint">
        A copy on loan cannot be edited or deleted — process the return first.
        Copies that have ever been borrowed cannot be deleted at all, because the
        loan history references them; withdraw them by setting MAINTENANCE,
        DAMAGED or LOST instead.
      </p>
    </div>
  );
}

function AddCopyForm({ onClose, onAdded }) {
  const [form, setForm] = useState({ bookId: '', accessionNumber: '' });
  const [fieldErrors, setFieldErrors] = useState({});
  const [error, setError] = useState(null);
  const add = useMutation((payload) => api.copies.add(payload));

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError(null);
    setFieldErrors({});

    const result = await add.run({
      bookId: Number(form.bookId),
      accessionNumber: form.accessionNumber.trim(),
    });

    if (result.ok) {
      onAdded(`Added copy ${result.data.accessionNumber} of "${result.data.bookTitle}".`);
    } else if (result.error.fieldErrors?.length) {
      const mapped = {};
      result.error.fieldErrors.forEach(({ field, message }) => {
        mapped[field] = message;
      });
      setFieldErrors(mapped);
    } else {
      setError(result.error.message);
    }
  };

  return (
    <div className="card mb-8 px-6 py-7">
      <div className="mb-5 flex items-center justify-between">
        <h2 className="font-display text-xl text-parchment">Add a physical copy</h2>
        <button type="button" className="btn-ghost text-xs" onClick={onClose}>Cancel</button>
      </div>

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
          <label htmlFor="c-book" className="field-label">Book ID</label>
          <input id="c-book" type="number"
                 className={`field ${fieldErrors.bookId ? 'field-error' : ''}`}
                 value={form.bookId}
                 onChange={(event) => setForm((f) => ({ ...f, bookId: event.target.value }))}
                 required />
          {fieldErrors.bookId && (
            <p className="mt-2 font-sans text-xs text-rust">{fieldErrors.bookId}</p>
          )}
        </div>
        <div>
          <label htmlFor="c-accession" className="field-label">Accession number</label>
          <input id="c-accession"
                 className={`field ${fieldErrors.accessionNumber ? 'field-error' : ''}`}
                 value={form.accessionNumber}
                 onChange={(event) =>
                   setForm((f) => ({ ...f, accessionNumber: event.target.value }))}
                 placeholder="LIB-2026-0001" required />
          {fieldErrors.accessionNumber && (
            <p className="mt-2 font-sans text-xs text-rust">
              {fieldErrors.accessionNumber}
            </p>
          )}
        </div>
        <div className="sm:col-span-2">
          <button type="submit" className="btn-primary" disabled={add.pending}>
            {add.pending ? 'Adding…' : 'Add copy'}
          </button>
          <p className="mt-3 font-sans text-xs text-faint">
            New copies always start AVAILABLE. The accession number must be unique
            across the library — it is how staff identify one exact object.
          </p>
        </div>
      </form>
    </div>
  );
}
