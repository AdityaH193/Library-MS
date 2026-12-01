import { useState } from 'react';
import { useAuth } from '../../context/AuthContext';

/**
 * Sign-in form.
 *
 * Built to read as part of ALORA rather than a generic login card: serif
 * heading, letter-spaced eyebrow label, amber focus states, and fields that sit
 * on the same near-black surfaces as the rest of the product.
 *
 * On errors it trusts the backend's message. `AuthService` returns one
 * identical response for a wrong password, an unknown email and a suspended
 * account, specifically so the endpoint cannot be used to discover which email
 * addresses are registered - so the UI must not try to be more helpful than
 * that, or it would undo the protection.
 */
export default function LoginForm({ onSwitchToRegister, justRegisteredEmail }) {
  const { signIn } = useAuth();
  const [email, setEmail] = useState(justRegisteredEmail ?? '');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (event) => {
    event.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await signIn(email.trim(), password);
      // No navigation here: the router redirects once isAuthenticated flips,
      // which keeps this component unaware of where a role should land.
    } catch (cause) {
      setError(cause.message ?? 'Sign in failed.');
      setPassword('');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="w-full" noValidate>
      <header className="mb-9">
        <p className="eyebrow mb-3">Member access</p>
        <h2 className="font-display text-display-sm font-normal text-parchment">
          Welcome back
        </h2>
        <p className="mt-3 font-sans text-sm leading-relaxed text-mist">
          Sign in to continue your reading.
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
        <div>
          <label htmlFor="login-email" className="field-label">
            Email
          </label>
          <input
            id="login-email"
            type="email"
            className="field"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            placeholder="you@example.com"
            autoComplete="email"
            required
            /* Autofocus only when the field is empty: focusing a prefilled
               field after registration would put the caret in the wrong box. */
            autoFocus={!justRegisteredEmail}
          />
        </div>

        <div>
          <div className="mb-2 flex items-baseline justify-between">
            <label htmlFor="login-password" className="field-label mb-0">
              Password
            </label>
            <button
              type="button"
              onClick={() => setShowPassword((value) => !value)}
              className="font-sans text-[0.7rem] uppercase tracking-[0.14em]
                         text-faint transition-colors duration-400 hover:text-amber"
            >
              {showPassword ? 'Hide' : 'Show'}
            </button>
          </div>
          <input
            id="login-password"
            type={showPassword ? 'text' : 'password'}
            className="field"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            placeholder="••••••••••••"
            autoComplete="current-password"
            required
            autoFocus={Boolean(justRegisteredEmail)}
          />
        </div>
      </div>

      <button
        type="submit"
        className="btn-primary mt-8 w-full py-3"
        disabled={submitting || !email || !password}
      >
        {submitting ? 'Signing in…' : 'Sign In'}
      </button>

      <div className="mt-7 space-y-4 text-center">
        <button
          type="button"
          className="font-sans text-xs text-faint transition-colors duration-400
                     hover:text-mist"
          /*
           * Honest about scope. There is no password-reset endpoint in the
           * backend, so this explains the current route rather than opening a
           * form that cannot work.
           */
          onClick={() =>
            setError('Password reset is not available yet. Please contact a librarian to reset your password.')
          }
        >
          Forgot password?
        </button>

        <div className="rule-fade h-px" />

        <p className="font-sans text-sm text-mist">
          Don&apos;t have an account?{' '}
          <button
            type="button"
            onClick={onSwitchToRegister}
            className="font-medium text-amber transition-colors duration-400
                       hover:text-amber-bright"
          >
            Create account
          </button>
        </p>
      </div>
    </form>
  );
}
