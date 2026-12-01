import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../lib/api';
import useApi, { useMutation } from '../../hooks/useApi';
import {
  EmptyState,
  ErrorState,
  PageHeading,
  SkeletonRows,
} from '../../components/ui/primitives';

/**
 * Catalogue management. Librarian and admin.
 *
 * This edits BIBLIOGRAPHIC records - a title, its ISBN, its author and subject.
 * Physical copies are a separate screen, because they are a separate thing:
 * cataloguing a book the library has ordered is not the same act as receiving a
 * box of four copies of it. That is the Phase 1 Book/BookCopy split carried all
 * the way to the interface.
 *
 * Editing a title also changes what the recommendation engine reads, since
 * title, description, author and category are its TF-IDF inputs. The backend
 * publishes a CatalogChangedEvent on save, which rebuilds the model - so an
 * edit here genuinely changes recommendations, and the form says so.
 */
export default function ManageBooksPage() {
  const [editing, setEditing] = useState(null); // book object, or 'new', or null
  const [notice, setNotice] = useState(null);
  const [query, setQuery] = useState('');

  const books = useApi(
    (signal) => api.books.search({ q: query, size: 50, sort: 'title' }, signal),
    [query],
  );

  const remove = useMutation((id) => api.books.remove(id));

  const handleDelete = async (book) => {
    const result = await remove.run(book.id);
    setNotice(
      result.ok
        ? { tone: 'success', text: `Removed "${book.title}" from the catalogue.` }
        : { tone: 'error', text: result.error.message },
    );
    if (result.ok) books.reload();
  };

  return (
    <div>
      <PageHeading
        eyebrow="Staff"
        title="Catalogue"
        description="Bibliographic records. Physical copies are managed separately."
        action={
          <button type="button" className="btn-primary" onClick={() => setEditing('new')}>
            Add title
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

      {editing && (
        <BookForm
          book={editing === 'new' ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={(message) => {
            setEditing(null);
            setNotice({ tone: 'success', text: message });
            books.reload();
          }}
        />
      )}

      <div className="card mb-7 px-5 py-4">
        <label htmlFor="manage-search" className="field-label">Find a title</label>
        <input id="manage-search" type="search" className="field" value={query}
               onChange={(event) => setQuery(event.target.value)}
               placeholder="Title, author, subject or ISBN…" />
      </div>

      {books.error ? (
        <ErrorState error={books.error} onRetry={books.reload} />
      ) : books.loading ? (
        <SkeletonRows rows={6} />
      ) : (books.data?.content ?? []).length === 0 ? (
        <EmptyState title="No titles found"
                    description="Adjust the search, or add a new title to the catalogue." />
      ) : (
        <div className="table-shell overflow-x-auto">
          <table className="w-full min-w-[52rem]">
            <thead>
              <tr>
                <th className="th">Title</th>
                <th className="th">Author</th>
                <th className="th">Category</th>
                <th className="th">Year</th>
                <th className="th">Copies</th>
                <th className="th" />
              </tr>
            </thead>
            <tbody>
              {books.data.content.map((book) => (
                <tr key={book.id}>
                  <td className="td">
                    <Link to={`/app/books/${book.id}`}
                          className="font-display text-base text-parchment
                                     transition-colors duration-400
                                     hover:text-amber-bright">
                      {book.title}
                    </Link>
                    <span className="mt-0.5 block font-mono text-[0.66rem] text-faint">
                      {book.isbn}
                    </span>
                  </td>
                  <td className="td text-mist">{book.author?.fullName}</td>
                  <td className="td text-lavender">{book.category?.name}</td>
                  <td className="td text-mist">{book.publicationYear ?? '—'}</td>
                  <td className="td">
                    {book.totalCopies === 0 ? (
                      <span className="text-faint">none held</span>
                    ) : (
                      <span className="text-mist">
                        {book.availableCopies}/{book.totalCopies} available
                      </span>
                    )}
                  </td>
                  <td className="td">
                    <div className="flex justify-end gap-2">
                      <button type="button" className="btn-secondary px-3 py-1.5 text-xs"
                              onClick={() => setEditing(book)}>
                        Edit
                      </button>
                      <button type="button" className="btn-danger px-3 py-1.5 text-xs"
                              disabled={remove.pending}
                              onClick={() => handleDelete(book)}>
                        Delete
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <p className="mt-6 font-sans text-xs leading-relaxed text-faint">
        Deleting a title also deletes its physical copies, because a copy has no
        meaning without its book. A title whose copies have been borrowed cannot
        be removed — the loan history references them.
      </p>
    </div>
  );
}

/**
 * Create / edit form.
 *
 * Author and category are entered as IDs because that is what the backend
 * accepts - the client is selecting existing records, not creating them. A
 * production build would swap these for searchable pickers backed by author and
 * category endpoints, which Phase 2 did not expose.
 */
function BookForm({ book, onClose, onSaved }) {
  const [form, setForm] = useState({
    title: book?.title ?? '',
    isbn: book?.isbn ?? '',
    description: book?.description ?? '',
    publicationYear: book?.publicationYear ?? '',
    authorId: book?.author?.id ?? '',
    categoryId: book?.category?.id ?? '',
  });
  const [fieldErrors, setFieldErrors] = useState({});
  const [error, setError] = useState(null);

  const save = useMutation((payload) =>
    book ? api.books.update(book.id, payload) : api.books.create(payload));

  const update = (key) => (event) =>
    setForm((previous) => ({ ...previous, [key]: event.target.value }));

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError(null);
    setFieldErrors({});

    const result = await save.run({
      title: form.title.trim(),
      isbn: form.isbn.trim(),
      description: form.description.trim() || null,
      publicationYear: Number(form.publicationYear),
      authorId: Number(form.authorId),
      categoryId: Number(form.categoryId),
    });

    if (result.ok) {
      onSaved(book ? `Updated "${result.data.title}".` : `Added "${result.data.title}".`);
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
      <div className="mb-6 flex items-center justify-between">
        <h2 className="font-display text-xl text-parchment">
          {book ? 'Edit title' : 'Add title'}
        </h2>
        <button type="button" className="btn-ghost text-xs" onClick={onClose}>
          Cancel
        </button>
      </div>

      {error && (
        <div role="alert"
             className="mb-5 rounded-lg border border-rust/35 bg-rust/10 px-4 py-3
                        font-sans text-sm text-rust">
          {error}
        </div>
      )}

      <form onSubmit={handleSubmit} noValidate>
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2">
          <Input id="b-title" label="Title" value={form.title}
                 onChange={update('title')} error={fieldErrors.title} required />
          <Input id="b-isbn" label="ISBN" value={form.isbn}
                 onChange={update('isbn')} error={fieldErrors.isbn}
                 placeholder="9780132350884" required />
          <Input id="b-year" label="Publication year" type="number"
                 value={form.publicationYear} onChange={update('publicationYear')}
                 error={fieldErrors.publicationYear} required />
          <div className="grid grid-cols-2 gap-4">
            <Input id="b-author" label="Author ID" type="number" value={form.authorId}
                   onChange={update('authorId')} error={fieldErrors.authorId} required />
            <Input id="b-category" label="Category ID" type="number"
                   value={form.categoryId} onChange={update('categoryId')}
                   error={fieldErrors.categoryId} required />
          </div>
        </div>

        <div className="mt-5">
          <label htmlFor="b-desc" className="field-label">Description</label>
          <textarea id="b-desc" rows={5}
                    className={`field resize-y ${fieldErrors.description ? 'field-error' : ''}`}
                    value={form.description} onChange={update('description')}
                    placeholder="What the book is about…" />
          {fieldErrors.description && (
            <p className="mt-2 font-sans text-xs text-rust">{fieldErrors.description}</p>
          )}
          {/*
            Worth saying out loud: the description is the largest contributor to
            this book's TF-IDF document, so a thin one weakens every
            recommendation involving it.
          */}
          <p className="mt-2 font-sans text-xs leading-relaxed text-faint">
            The description, title, author and category are what the
            recommendation engine compares. A substantial description makes this
            title far easier to match — a one-line description gives it almost
            nothing to work with.
          </p>
        </div>

        <button type="submit" className="btn-primary mt-7" disabled={save.pending}>
          {save.pending ? 'Saving…' : book ? 'Save changes' : 'Add to catalogue'}
        </button>
      </form>
    </div>
  );
}

function Input({ id, label, error, type = 'text', ...props }) {
  return (
    <div>
      <label htmlFor={id} className="field-label">{label}</label>
      <input id={id} type={type} className={`field ${error ? 'field-error' : ''}`}
             aria-invalid={Boolean(error)} {...props} />
      {error && <p className="mt-2 font-sans text-xs text-rust">{error}</p>}
    </div>
  );
}
