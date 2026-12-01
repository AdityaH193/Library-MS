import { useState } from 'react';
import { api } from '../lib/api';
import { useAuth } from '../context/AuthContext';
import { useMutation } from '../hooks/useApi';
import {
  Badge,
  DetailRow,
  PageHeading,
  formatDate,
} from '../components/ui/primitives';

/**
 * Profile self-service.
 *
 * Editable: first name, last name, phone. That is exactly what the backend's
 * UpdateProfileRequest accepts, and the omissions are deliberate on its side:
 *
 *   email    - the login identifier; changing it needs a verification flow
 *   password - needs current-password confirmation to be safe against a
 *              stolen token, so it is a separate endpoint that does not exist yet
 *   status   - a member who could set this could lift their own suspension
 *   roles    - a member who could set this could grant themselves ADMIN
 *
 * Rather than render disabled inputs for those, the page shows them as read-only
 * facts and says why. A greyed-out field invites people to hunt for the way to
 * enable it.
 */
export default function ProfilePage() {
  const { user, refresh } = useAuth();
  const [form, setForm] = useState({
    firstName: user?.firstName ?? '',
    lastName: user?.lastName ?? '',
    phone: user?.phone ?? '',
  });
  const [notice, setNotice] = useState(null);
  const [fieldErrors, setFieldErrors] = useState({});

  const save = useMutation((payload) => api.users.updateMe(payload));

  const update = (key) => (event) => {
    setForm((previous) => ({ ...previous, [key]: event.target.value }));
    setFieldErrors((previous) => {
      if (!previous[key]) return previous;
      const next = { ...previous };
      delete next[key];
      return next;
    });
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    setNotice(null);
    setFieldErrors({});

    const result = await save.run({
      firstName: form.firstName.trim(),
      lastName: form.lastName.trim(),
      phone: form.phone.trim(),
    });

    if (result.ok) {
      await refresh();
      setNotice({ tone: 'success', text: 'Profile updated.' });
    } else if (result.error.fieldErrors?.length) {
      const mapped = {};
      result.error.fieldErrors.forEach(({ field, message }) => {
        mapped[field] = message;
      });
      setFieldErrors(mapped);
    } else {
      setNotice({ tone: 'error', text: result.error.message });
    }
  };

  const dirty =
    form.firstName !== (user?.firstName ?? '') ||
    form.lastName !== (user?.lastName ?? '') ||
    form.phone !== (user?.phone ?? '');

  return (
    <div className="max-w-3xl">
      <PageHeading
        eyebrow="Account"
        title="Profile"
        description="Your details as the library holds them."
      />

      {notice && (
        <div
          role="status"
          className={`mb-7 rounded-lg border px-4 py-3 font-sans text-sm
                      animate-fade-up ${
            notice.tone === 'success'
              ? 'border-sage/35 bg-sage/10 text-sage'
              : 'border-rust/35 bg-rust/10 text-rust'
          }`}
        >
          {notice.text}
        </div>
      )}

      <form onSubmit={handleSubmit} className="card mb-8 px-6 py-7" noValidate>
        <h2 className="mb-6 font-display text-xl text-parchment">Editable details</h2>

        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2">
          <div>
            <label htmlFor="p-first" className="field-label">First name</label>
            <input id="p-first" className={`field ${fieldErrors.firstName ? 'field-error' : ''}`}
                   value={form.firstName} onChange={update('firstName')} required />
            {fieldErrors.firstName && (
              <p className="mt-2 font-sans text-xs text-rust">{fieldErrors.firstName}</p>
            )}
          </div>
          <div>
            <label htmlFor="p-last" className="field-label">Last name</label>
            <input id="p-last" className={`field ${fieldErrors.lastName ? 'field-error' : ''}`}
                   value={form.lastName} onChange={update('lastName')} required />
            {fieldErrors.lastName && (
              <p className="mt-2 font-sans text-xs text-rust">{fieldErrors.lastName}</p>
            )}
          </div>
        </div>

        <div className="mt-5">
          <label htmlFor="p-phone" className="field-label">Phone</label>
          <input id="p-phone" className={`field ${fieldErrors.phone ? 'field-error' : ''}`}
                 value={form.phone} onChange={update('phone')}
                 placeholder="+91 90000 00000" />
          {fieldErrors.phone && (
            <p className="mt-2 font-sans text-xs text-rust">{fieldErrors.phone}</p>
          )}
        </div>

        <div className="mt-7 flex items-center gap-3">
          <button type="submit" className="btn-primary" disabled={save.pending || !dirty}>
            {save.pending ? 'Saving…' : 'Save changes'}
          </button>
          {dirty && (
            <button type="button" className="btn-ghost text-xs"
                    onClick={() => setForm({
                      firstName: user?.firstName ?? '',
                      lastName: user?.lastName ?? '',
                      phone: user?.phone ?? '',
                    })}>
              Discard
            </button>
          )}
        </div>
      </form>

      <div className="card px-6 py-7">
        <h2 className="mb-2 font-display text-xl text-parchment">Library record</h2>
        <p className="mb-5 font-sans text-xs leading-relaxed text-faint">
          These are set by the library and cannot be changed here. Your email is
          your sign-in identifier, and roles and account status are managed by an
          administrator.
        </p>
        <dl>
          <DetailRow label="Email">{user?.email}</DetailRow>
          <DetailRow label="Member since">{formatDate(user?.membershipDate)}</DetailRow>
          <DetailRow label="Status"><Badge status={user?.status} /></DetailRow>
          <DetailRow label="Roles">
            <span className="flex flex-wrap justify-end gap-1.5">
              {(user?.roles ?? []).map((role) => (
                <Badge key={role} status={role} />
              ))}
            </span>
          </DetailRow>
        </dl>
      </div>

      <p className="mt-6 font-sans text-xs leading-relaxed text-faint">
        To change your password, contact a librarian. ALORA does not yet have a
        self-service password change, because doing it safely requires confirming
        your current password — which is a backend capability that has not been
        built.
      </p>
    </div>
  );
}
