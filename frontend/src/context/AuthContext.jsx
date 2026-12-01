import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from 'react';
import { api, tokenStore, onUnauthorized } from '../lib/api';

/**
 * Authentication and role state for the whole app.
 *
 * Holds the signed-in user and exposes role helpers. Roles are read from the
 * user object the backend returns rather than decoded from the JWT payload:
 * the token is only base64, so anything read out of it client-side is
 * attacker-controlled. These flags therefore drive UI VISIBILITY ONLY - every
 * real decision is enforced server-side by Spring Security, and a member who
 * forges `isAdmin` in devtools still gets a 403 from the API.
 */

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(() => tokenStore.getUser());
  const [token, setToken] = useState(() => tokenStore.get());
  // Starts true whenever a token exists: we have a cached user but must confirm
  // the token is still valid before trusting it.
  const [loading, setLoading] = useState(() => Boolean(tokenStore.get()));

  const signOut = useCallback(async () => {
    /*
     * Call the backend first, then clear locally.
     *
     * The backend's /auth/logout cannot revoke a stateless JWT and says so in
     * its own response - it clears the security context and nothing more. The
     * meaningful part of signing out is therefore discarding the token here,
     * which is why local cleanup runs even if the request fails.
     */
    try {
      if (tokenStore.get()) await api.auth.logout();
    } catch {
      /* a failed logout must never leave the user stuck signed in */
    }
    tokenStore.clear();
    setToken(null);
    setUser(null);
  }, []);

  /* Any 401 anywhere in the app drops the session, so an expired token does
     not leave the UI in a half-signed-in state showing empty panels. */
  useEffect(() => onUnauthorized(() => {
    tokenStore.clear();
    setToken(null);
    setUser(null);
  }), []);

  /* Confirm a restored token is still valid, and refresh the cached user. */
  useEffect(() => {
    if (!token) {
      setLoading(false);
      return undefined;
    }
    const controller = new AbortController();
    (async () => {
      try {
        const fresh = await api.users.me(controller.signal);
        setUser(fresh);
        tokenStore.setUser(fresh);
      } catch (error) {
        if (error?.name !== 'AbortError') {
          // 401 is handled by the listener above; anything else (the backend
          // being down, say) should not silently sign the user out.
          if (error?.status === 401) {
            tokenStore.clear();
            setToken(null);
            setUser(null);
          }
        }
      } finally {
        setLoading(false);
      }
    })();
    return () => controller.abort();
  }, [token]);

  const signIn = useCallback(async (email, password) => {
    const result = await api.auth.login({ email, password });
    tokenStore.set(result.token);
    tokenStore.setUser(result.user);
    setToken(result.token);
    setUser(result.user);
    return result.user;
  }, []);

  const register = useCallback(async (payload) => {
    // Registration deliberately does not sign the user in: the backend returns
    // the created user, not a token, so that a future email-verification step
    // can be inserted without changing the login contract.
    return api.auth.register(payload);
  }, []);

  const value = useMemo(() => {
    const roles = user?.roles ?? [];
    const has = (role) => roles.includes(role);
    return {
      user,
      token,
      loading,
      isAuthenticated: Boolean(token && user),
      roles,
      isAdmin: has('ADMIN'),
      isLibrarian: has('LIBRARIAN'),
      isMember: has('MEMBER'),
      /** Anyone who works the desk. Roles are additive, so an admin is staff. */
      isStaff: has('LIBRARIAN') || has('ADMIN'),
      signIn,
      register,
      signOut,
      refresh: async () => {
        const fresh = await api.users.me();
        setUser(fresh);
        tokenStore.setUser(fresh);
        return fresh;
      },
    };
  }, [user, token, loading, signIn, register, signOut]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside <AuthProvider>');
  }
  return context;
}
