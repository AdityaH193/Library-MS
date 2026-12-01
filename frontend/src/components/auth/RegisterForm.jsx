import { useState } from 'react';
import { useAuth } from '../../context/AuthContext';

/**
 * Registration form.
 *
 * Mirrors the backend's `RegisterRequest` exactly - firstName, lastName, email,
 * password, optional phone. Notably there is NO role selector: the backend
 * always creates a MEMBER, because a public endpoint that accepted a role would
 * let anyone register as ADMIN. Staff accounts are created by an admin.
 *
 * Validation is deliberately duplicated, not delegated. The client checks
 * mirror the server's Bean Validation rules so a user gets an answer without a
 * round trip, but the server remains the authority - and when it disagrees, its
 * `fieldErrors` are mapped straight onto the inputs below.
 */

// Mirrors @Size(min = 8, max = 72) on RegisterRequest.password.
const MIN_PASSWORD = 8;

export default function RegisterForm({ onSwitchToLogin, onRegistered }) {
  const { register } = useAuth();
  const [form, setForm] = useState({
    firstName: '',
    lastName: '',
    email: '',
    password: '',
    confirmPassword: '',
    phone: '',
  });
  const [fieldErrors, setFieldErrors] = useState({});
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  const update = (key) => (event) => {
    setForm((previous) => ({ ...previous, [key]: event.target.value }));
    // Clear a field's error as soon as it is edited; leaving stale errors in
    // place while someone types is needlessly discouraging.
    setFieldErrors((previous) => {
      if (!previous[key]) return previous;
      const next = { ...previous };
      delete next[key];
      return next;
    });
  };

  /** Client-side mirror of the server rules. Returns a field -> message map. */
  const validate = () => {
    const errors = {};
    if (!form.firstName.trim()) errors.firstName = 'First name is required';
    if (!form.lastName.trim()) errors.lastName = 'Last name is required';
    if (!form.email.trim()) errors.email = 'Email is required';
    else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email.trim())) {
      errors.email = 'Enter a valid email address';
    }
    if (form.password.length < MIN_PASSWORD) {
      errors.password = `Password must be at least ${MIN_PASSWORD} characters`;
    }
    // Confirmation is a client-only courtesy: the backend has no such field,
    // and a typo in a password nobody can see is a bad first experience.
    if (form.confirmPassword !== form.password) {
      errors.confirmPassword = 'Passwords do not match';
    }
    if (form.phone && !/^[0-9+ ()-]{7,20}$/.test(form.phone.trim())) {
      errors.phone = 'Enter a valid phone number, or leave it empty';
    }
    return errors;
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError(null);

    const errors = validate();
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      return;
    }

    setSubmitting(true);
    try {
      await register({
        firstName: form.firstName.trim(),
        lastName: form.lastName.trim(),
        email: form.email.trim(),
        password: form.password,
        phone: form.phone.trim() || undefined,
      });
      onRegistered?.(form.email.trim());
    } catch (cause) {
      /*
       * Map the backend's structured fieldErrors onto the inputs. This is why
       * ApiError preserves them - a 400 from Bean Validation knows exactly
       * which fields failed, and discarding that to show one generic banner
       * would waste it.
       */
      if (cause.fieldErrors?.length) {
        const mapped = {};
        cause.fieldErrors.forEach(({ field, message }) => {
          mapped[field] = message;
        });
        setFieldErrors(mapped);
      } else {
        setError(cause.message ?? 'Registration failed.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  const strength = passwordStrength(form.password);

  return (
    <form onSubmit={handleSubmit} className="w-full" noValidate>
      <header className="mb-8">
        <p className="eyebrow mb-3">Join ALORA</p>
        <h2 className="font-display text-display-sm font-normal text-parchment">
          Create account
        </h2>
        <p className="mt-3 font-sans text-sm leading-relaxed text-mist">
          A library card for a thousand lives.
        </p>
      </header>

      {error && (
        <div
          role="alert"
          className="mb-6 rounded-lg border border-rust/35 bg-rust/10 px-4 py-3
                     font-sans text-sm text-rust animate-fade-up"
        >
          {error}
        </div>
      )}

      <div className="space-y-5">
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2">
          <Field
            id="reg-first" label="First name" value={form.firstName}
            onChange={update('firstName')} error={fieldErrors.firstName}
            autoComplete="given-name" autoFocus
          />
          <Field
            id="reg-last" label="Last name" value={form.lastName}
            onChange={update('lastName')} error={fieldErrors.lastName}
            autoComplete="family-name"
          />
        </div>

        <Field
          id="reg-email" label="Email" type="email" value={form.email}
          onChange={update('email')} error={fieldErrors.email}
          placeholder="you@example.com" autoComplete="email"
        />

        <div>
          <Field
            id="reg-password" label="Password" type="password" value={form.password}
            onChange={update('password')} error={fieldErrors.password}
            placeholder="At least 8 characters" autoComplete="new-password"
          />
          {form.password && !fieldErrors.password && (
            <div className="mt-2.5 flex items-center gap-3">
              <div className="flex h-1 flex-1 gap-1">
                {[0, 1, 2, 3].map((step) => (
                  <span
                    key={step}
                    className="h-full flex-1 rounded-full transition-colors duration-400"
                    style={{
                      backgroundColor:
                        step < strength.score ? strength.color : '#352C26',
                    }}
                  />
                ))}
              </div>
              <span className="font-sans text-[0.68rem] uppercase tracking-[0.12em]"
                    style={{ color: strength.color }}>
                {strength.label}
              </span>
            </div>
          )}
        </div>

        <Field
          id="reg-confirm" label="Confirm password" type="password"
          value={form.confirmPassword} onChange={update('confirmPassword')}
          error={fieldErrors.confirmPassword} autoComplete="new-password"
        />

        <Field
          id="reg-phone" label="Phone (optional)" value={form.phone}
          onChange={update('phone')} error={fieldErrors.phone}
          placeholder="+91 90000 00000" autoComplete="tel"
        />
      </div>

      <button type="submit" className="btn-primary mt-8 w-full py-3" disabled={submitting}>
        {submitting ? 'Creating account…' : 'Create Account'}
      </button>

      <div className="mt-7 text-center">
        <div className="rule-fade mb-5 h-px" />
        <p className="font-sans text-sm text-mist">
          Already have an account?{' '}
          <button
            type="button"
            onClick={onSwitchToLogin}
            className="font-medium text-amber transition-colors duration-400
                       hover:text-amber-bright"
          >
            Sign in
          </button>
        </p>
      </div>
    </form>
  );
}

/** A labelled input with inline error text, so the markup stays flat above. */
function Field({ id, label, error, type = 'text', ...props }) {
  return (
    <div>
      <label htmlFor={id} className="field-label">
        {label}
      </label>
      <input
        id={id}
        type={type}
        className={`field ${error ? 'field-error' : ''}`}
        aria-invalid={Boolean(error)}
        aria-describedby={error ? `${id}-error` : undefined}
        {...props}
      />
      {error && (
        <p id={`${id}-error`} className="mt-2 font-sans text-xs text-rust">
          {error}
        </p>
      )}
    </div>
  );
}

/**
 * A length-and-variety heuristic, shown as guidance only.
 *
 * Deliberately not a gate: the backend requires 8 characters and nothing more,
 * because complexity rules push people toward predictable patterns like
 * "Passw0rd!" while a long passphrase scores badly and is far stronger. So this
 * informs, and never blocks.
 */
function passwordStrength(password) {
  // Same values as the tailwind tokens (ink.border, rust, ochre, amber, sage).
  if (!password) return { score: 0, label: '', color: '#352C26' };
  let score = 0;
  if (password.length >= 8) score += 1;
  if (password.length >= 14) score += 1;
  if (/[a-z]/.test(password) && /[A-Z0-9]/.test(password)) score += 1;
  if (/[^\w\s]/.test(password) || password.length >= 20) score += 1;

  const scale = [
    { label: 'Too short', color: '#C07A64' },
    { label: 'Weak', color: '#C07A64' },
    { label: 'Fair', color: '#B59872' },
    { label: 'Good', color: '#CDB497' },
    { label: 'Strong', color: '#A5A27F' },
  ];
  return { score, ...scale[score] };
}
