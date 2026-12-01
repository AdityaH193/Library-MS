import { useState } from 'react';
import { api } from '../../lib/api';
import useApi, { useMutation } from '../../hooks/useApi';
import { useAuth } from '../../context/AuthContext';
import {
  Badge,
  EmptyState,
  ErrorState,
  PageHeading,
  SkeletonRows,
  StatCard,
  formatDate,
  formatEnum,
} from '../../components/ui/primitives';

/**
 * User management. Admin only.
 *
 * This is the only route in ALORA that can create a privileged account, which is
 * exactly why public registration has no role field: escalation lives behind an
 * admin-only door rather than on an open endpoint.
 *
 * Two backend rules are reflected here:
 *
 *   An admin cannot move their own account out of ACTIVE. Suspending the last
 *   reachable admin would leave nobody able to undo it, so the backend refuses
 *   and the control is disabled rather than offered and rejected.
 *
 *   Roles are additive, not exclusive. Granting LIBRARIAN to an admin leaves
 *   them holding both, because User.roles is a Set - which is why the schema
 *   modelled this as many-to-many rather than a single column.
 */

const STATUSES = ['ACTIVE', 'SUSPENDED', 'EXPIRED'];
const GRANTABLE_ROLES = ['MEMBER', 'LIBRARIAN', 'ADMIN'];

export default function ManageUsersPage() {
  const { user: currentUser } = useAuth();
  const [notice, setNotice] = useState(null);
  const [creating, setCreating] = useState(false);
  const [search, setSearch] = useState('');

  const users = useApi((signal) => api.admin.users(signal), []);
  const setStatus = useMutation(({ id, status }) => api.admin.setStatus(id, status));
  const grantRole = useMutation(({ id, role }) => api.admin.grantRole(id, role));

  const rows = (users.data ?? []).filter((candidate) => {
    if (!search) return true;
    const needle = search.toLowerCase();
    return (
      candidate.email.toLowerCase().includes(needle) ||
      `${candidate.firstName} ${candidate.lastName}`.toLowerCase().includes(needle)
    );
  });

  const counts = (users.data ?? []).reduce(
    (totals, candidate) => {
      candidate.roles.forEach((role) => {
        totals[role] = (totals[role] ?? 0) + 1;
      });
      if (candidate.status === 'SUSPENDED') totals.suspended += 1;
      return totals;
    },
    { suspended: 0 },
  );

  const act = async (action, payload, describe) => {
    const result = await action.run(payload);
    setNotice(
      result.ok
        ? { tone: 'success', text: describe(result.data) }
        : { tone: 'error', text: result.error.message },
    );
    if (result.ok) users.reload();
  };

  return (
    <div>
      <PageHeading
        eyebrow="Administrator"
        title="Users"
        description="Members and staff. This is the only place a privileged account can be created."
        action={
          <button type="button" className="btn-primary"
                  onClick={() => setCreating((open) => !open)}>
            {creating ? 'Close' : 'Add staff'}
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

      {creating && (
        <CreateStaffForm
          onClose={() => setCreating(false)}
          onCreated={(message) => {
            setCreating(false);
            setNotice({ tone: 'success', text: message });
            users.reload();
          }}
        />
      )}

      <div className="mb-8 grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatCard label="Members" value={counts.MEMBER ?? 0} icon="◈" />
        <StatCard label="Librarians" value={counts.LIBRARIAN ?? 0} tone="lavender" />
        <StatCard label="Admins" value={counts.ADMIN ?? 0} tone="amber" />
        <StatCard label="Suspended" value={counts.suspended}
                  tone={counts.suspended > 0 ? 'danger' : 'default'} />
      </div>

      <div className="card mb-7 px-5 py-4">
        <label htmlFor="user-search" className="field-label">Find a user</label>
        <input id="user-search" type="search" className="field" value={search}
               onChange={(event) => setSearch(event.target.value)}
               placeholder="Name or email…" />
      </div>

      {users.error ? (
        <ErrorState error={users.error} onRetry={users.reload} />
      ) : users.loading ? (
        <SkeletonRows rows={6} />
      ) : rows.length === 0 ? (
        <EmptyState title="No users found" description="Adjust the search." />
      ) : (
        <div className="table-shell overflow-x-auto">
          <table className="w-full min-w-[58rem]">
            <thead>
              <tr>
                <th className="th">User</th>
                <th className="th">Roles</th>
                <th className="th">Member since</th>
                <th className="th">Status</th>
                <th className="th">Grant role</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((candidate) => {
                const isSelf = candidate.id === currentUser?.id;
                return (
                  <tr key={candidate.id}>
                    <td className="td">
                      <span className="text-parchment/90">
                        {candidate.firstName} {candidate.lastName}
                        {isSelf && (
                          <span className="ml-2 font-sans text-[0.62rem] uppercase
                                           tracking-[0.12em] text-amber">
                            you
                          </span>
                        )}
                      </span>
                      <span className="mt-0.5 block font-sans text-[0.66rem] text-faint">
                        {candidate.email}
                      </span>
                    </td>
                    <td className="td">
                      <span className="flex flex-wrap gap-1.5">
                        {candidate.roles.map((role) => (
                          <Badge key={role} status={role} />
                        ))}
                      </span>
                    </td>
                    <td className="td text-mist">
                      {formatDate(candidate.membershipDate)}
                    </td>
                    <td className="td">
                      <select
                        className="field py-1.5 text-xs"
                        value={candidate.status}
                        /* An admin cannot suspend themselves - the backend
                           refuses, so the control is disabled rather than
                           offered and rejected. */
                        disabled={setStatus.pending || isSelf}
                        title={isSelf ? 'You cannot change your own status' : undefined}
                        onChange={(event) =>
                          act(setStatus, { id: candidate.id, status: event.target.value },
                            (updated) => `${updated.email} is now ${formatEnum(updated.status)}.`)}
                      >
                        {STATUSES.map((status) => (
                          <option key={status} value={status}>{formatEnum(status)}</option>
                        ))}
                      </select>
                    </td>
                    <td className="td">
                      <select
                        className="field py-1.5 text-xs"
                        value=""
                        disabled={grantRole.pending}
                        onChange={(event) => {
                          if (!event.target.value) return;
                          act(grantRole, { id: candidate.id, role: event.target.value },
                            (updated) => `${updated.email} now holds ${updated.roles.map(formatEnum).join(', ')}.`);
                          event.target.value = '';
                        }}
                        aria-label={`Grant a role to ${candidate.email}`}
                      >
                        <option value="">Add role…</option>
                        {GRANTABLE_ROLES
                          .filter((role) => !candidate.roles.includes(role))
                          .map((role) => (
                            <option key={role} value={role}>{formatEnum(role)}</option>
                          ))}
                      </select>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      <p className="mt-6 font-sans text-xs leading-relaxed text-faint">
        Roles are additive — granting LIBRARIAN to an admin leaves them holding
        both. There is no way to remove a role through the API yet. A role change
        takes effect when the user next signs in, because roles travel inside the
        JWT rather than being read from the database on every request.
      </p>
    </div>
  );
}

function CreateStaffForm({ onClose, onCreated }) {
  const [form, setForm] = useState({
    firstName: '', lastName: '', email: '', password: '', role: 'LIBRARIAN',
  });
  const [fieldErrors, setFieldErrors] = useState({});
  const [error, setError] = useState(null);
  const create = useMutation((payload) => api.admin.createStaff(payload));

  const update = (key) => (event) =>
    setForm((previous) => ({ ...previous, [key]: event.target.value }));

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError(null);
    setFieldErrors({});

    const result = await create.run({
      firstName: form.firstName.trim(),
      lastName: form.lastName.trim(),
      email: form.email.trim(),
      password: form.password,
      role: form.role,
    });

    if (result.ok) {
      onCreated(`Created ${result.data.email} as ${result.data.roles.join(', ')}.`);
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
        <h2 className="font-display text-xl text-parchment">Create a staff account</h2>
        <button type="button" className="btn-ghost text-xs" onClick={onClose}>Cancel</button>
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
          <Input id="s-first" label="First name" value={form.firstName}
                 onChange={update('firstName')} error={fieldErrors.firstName} required />
          <Input id="s-last" label="Last name" value={form.lastName}
                 onChange={update('lastName')} error={fieldErrors.lastName} required />
          <Input id="s-email" label="Email" type="email" value={form.email}
                 onChange={update('email')} error={fieldErrors.email} required />
          <Input id="s-password" label="Password" type="password" value={form.password}
                 onChange={update('password')} error={fieldErrors.password}
                 placeholder="At least 8 characters" required />
          <div>
            <label htmlFor="s-role" className="field-label">Role</label>
            <select id="s-role" className="field" value={form.role}
                    onChange={update('role')}>
              <option value="LIBRARIAN">Librarian</option>
              <option value="ADMIN">Administrator</option>
              <option value="MEMBER">Member</option>
            </select>
            {fieldErrors.role && (
              <p className="mt-2 font-sans text-xs text-rust">{fieldErrors.role}</p>
            )}
          </div>
        </div>

        <button type="submit" className="btn-primary mt-7" disabled={create.pending}>
          {create.pending ? 'Creating…' : 'Create account'}
        </button>
        <p className="mt-3 font-sans text-xs text-faint">
          The password is hashed with BCrypt before it is stored. Ask the new
          member of staff to change it after their first sign-in.
        </p>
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
