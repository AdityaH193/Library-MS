/**
 * ALORA API client.
 *
 * One thin wrapper over fetch, mapping the existing Spring Boot endpoints. No
 * axios: fetch covers everything needed here, and a dependency earns its place
 * by doing something fetch cannot.
 *
 * Two things this centralises:
 *
 *  1. THE BEARER HEADER. Every authenticated call needs it, and a token read
 *     scattered through components is how a request eventually ships without
 *     one.
 *  2. THE ERROR SHAPE. The backend returns a consistent ApiError JSON
 *     ({ status, error, message, path, fieldErrors }) for every failure. This
 *     parses it into a typed Error so UI code can branch on `error.code` and
 *     render `error.fieldErrors` without re-parsing responses everywhere.
 */

/*
 * Same-origin '/api' by default, which the Vite dev server proxies to
 * localhost:8080. Overridable for a deployed build where the API lives
 * elsewhere.
 */
const BASE_URL = import.meta.env.VITE_API_URL ?? '/api';

const TOKEN_KEY = 'alora.token';
const USER_KEY = 'alora.user';

/* -------------------------------------------------------------------------
   Token storage
   -------------------------------------------------------------------------
   localStorage rather than a cookie, because the backend authenticates with an
   Authorization header and keeps no session - so there is nothing for a cookie
   to carry, and CSRF is correctly disabled server-side.

   The honest trade-off: localStorage is readable by any script on the origin,
   so an XSS bug exposes the token. The mitigations that apply here are React's
   escaping-by-default, never using dangerouslySetInnerHTML on server data, and
   the short token lifetime configured in app.jwt.expiration-ms. A production
   deployment wanting to close this properly would move to an httpOnly refresh
   cookie, which is a backend change and out of scope for Phase 4.
*/
export const tokenStore = {
  get: () => {
    try {
      return localStorage.getItem(TOKEN_KEY);
    } catch {
      // Private browsing modes can throw on access rather than return null.
      return null;
    }
  },
  set: (token) => {
    try {
      localStorage.setItem(TOKEN_KEY, token);
    } catch {
      /* non-fatal: the session simply will not survive a reload */
    }
  },
  clear: () => {
    try {
      localStorage.removeItem(TOKEN_KEY);
      localStorage.removeItem(USER_KEY);
    } catch {
      /* ignore */
    }
  },
  getUser: () => {
    try {
      const raw = localStorage.getItem(USER_KEY);
      return raw ? JSON.parse(raw) : null;
    } catch {
      return null;
    }
  },
  setUser: (user) => {
    try {
      localStorage.setItem(USER_KEY, JSON.stringify(user));
    } catch {
      /* ignore */
    }
  },
};

/** An API failure carrying the backend's structured error detail. */
export class ApiError extends Error {
  constructor(status, code, message, fieldErrors) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    /** Per-field messages from Bean Validation, or null. */
    this.fieldErrors = fieldErrors ?? null;
  }

  /** True when the caller should be sent back to sign in. */
  get isUnauthenticated() {
    return this.status === 401;
  }

  /** True when authenticated but not permitted - retrying will not help. */
  get isForbidden() {
    return this.status === 403;
  }
}

/** Subscribers notified on 401, so the app can clear session state centrally. */
const unauthorizedListeners = new Set();
export function onUnauthorized(listener) {
  unauthorizedListeners.add(listener);
  return () => unauthorizedListeners.delete(listener);
}

async function request(path, { method = 'GET', body, signal, auth = true } = {}) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';

  if (auth) {
    const token = tokenStore.get();
    if (token) headers.Authorization = `Bearer ${token}`;
  }

  let response;
  try {
    response = await fetch(`${BASE_URL}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    });
  } catch (cause) {
    // An aborted request is a normal part of navigation, not a failure to show.
    if (cause?.name === 'AbortError') throw cause;
    throw new ApiError(0, 'NETWORK_ERROR',
      'Could not reach the library service. Check that the backend is running.');
  }

  // 204 No Content: a return, a delete. There is no body to parse.
  if (response.status === 204) return null;

  const text = await response.text();
  let payload = null;
  if (text) {
    try {
      payload = JSON.parse(text);
    } catch {
      payload = null;
    }
  }

  if (!response.ok) {
    if (response.status === 401) {
      unauthorizedListeners.forEach((listener) => listener());
    }
    throw new ApiError(
      response.status,
      payload?.error ?? 'UNKNOWN_ERROR',
      payload?.message ?? `Request failed with status ${response.status}`,
      payload?.fieldErrors,
    );
  }

  return payload;
}

/** Builds a query string, omitting empty values so filters stay optional. */
function query(params = {}) {
  const search = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      search.append(key, String(value));
    }
  });
  const string = search.toString();
  return string ? `?${string}` : '';
}

/* =========================================================================
   Endpoints, grouped to mirror the backend controllers
   ========================================================================= */

export const api = {
  auth: {
    register: (payload) =>
      request('/auth/register', { method: 'POST', body: payload, auth: false }),
    login: (payload) =>
      request('/auth/login', { method: 'POST', body: payload, auth: false }),
    logout: () => request('/auth/logout', { method: 'POST' }),
  },

  users: {
    me: (signal) => request('/users/me', { signal }),
    updateMe: (payload) => request('/users/me', { method: 'PUT', body: payload }),
  },

  books: {
    /** Paged search. Every filter is optional; omitted ones are not applied. */
    search: (params, signal) => request(`/books/search${query(params)}`, { signal }),
    list: (signal) => request('/books', { signal }),
    get: (id, signal) => request(`/books/${id}`, { signal }),
    create: (payload) => request('/books', { method: 'POST', body: payload }),
    update: (id, payload) => request(`/books/${id}`, { method: 'PUT', body: payload }),
    remove: (id) => request(`/books/${id}`, { method: 'DELETE' }),
  },

  /**
   * Catalogue categories. Each row carries its own `bookCount`, which is why
   * useCategories does not need to download the whole catalogue to count them.
   */
  categories: {
    list: (signal) => request('/categories', { signal }),
  },

  copies: {
    list: (bookId, signal) => request(`/copies${query({ bookId })}`, { signal }),
    get: (id, signal) => request(`/copies/${id}`, { signal }),
    add: (payload) => request('/copies', { method: 'POST', body: payload }),
    setStatus: (id, status) =>
      request(`/copies/${id}/status`, { method: 'PATCH', body: { status } }),
    remove: (id) => request(`/copies/${id}`, { method: 'DELETE' }),
  },

  borrowings: {
    /** userId is only accepted from staff; members borrow for themselves. */
    borrow: (bookId, userId) =>
      request('/borrowings', { method: 'POST', body: { bookId, userId } }),
    mine: (signal) => request('/borrowings/my', { signal }),
    all: (signal) => request('/borrowings/all', { signal }),
    overdue: (signal) => request('/borrowings/overdue', { signal }),
    get: (id, signal) => request(`/borrowings/${id}`, { signal }),
    returnBook: (id) => request(`/borrowings/${id}/return`, { method: 'POST' }),
    renew: (id) => request(`/borrowings/${id}/renew`, { method: 'POST' }),
  },

  reservations: {
    create: (bookId) => request('/reservations', { method: 'POST', body: { bookId } }),
    mine: (signal) => request('/reservations/my', { signal }),
    all: (signal) => request('/reservations/all', { signal }),
    cancel: (id) => request(`/reservations/${id}`, { method: 'DELETE' }),
  },

  fines: {
    mine: (signal) => request('/fines/my', { signal }),
    outstanding: (signal) => request('/fines/my/outstanding', { signal }),
    all: (signal) => request('/fines/all', { signal }),
    pay: (id) => request(`/fines/${id}/pay`, { method: 'POST' }),
    waive: (id) => request(`/fines/${id}/waive`, { method: 'POST' }),
  },

  recommendations: {
    /*
     * No userId parameter, deliberately - the backend resolves the member from
     * the JWT and ignores any id in the query string. Passing one here would
     * imply the API honours it.
     */
    mine: (limit, signal) => request(`/recommendations${query({ limit })}`, { signal }),
    similarTo: (bookId, limit, signal) =>
      request(`/recommendations/similar/${bookId}${query({ limit })}`, { signal }),
    model: (signal) => request('/recommendations/model', { signal }),
  },

  analytics: {
    overview: (signal) => request('/analytics/overview', { signal }),
    catalog: (signal) => request('/analytics/catalog', { signal }),
    users: (signal) => request('/analytics/users', { signal }),
    borrowing: (signal) => request('/analytics/borrowing', { signal }),
    fines: (signal) => request('/analytics/fines', { signal }),
    reservations: (signal) => request('/analytics/reservations', { signal }),
    popularBooks: (limit, signal) =>
      request(`/analytics/popular-books${query({ limit })}`, { signal }),
    popularCategories: (limit, signal) =>
      request(`/analytics/popular-categories${query({ limit })}`, { signal }),
    borrowingTrend: (months, signal) =>
      request(`/analytics/borrowing-trend${query({ months })}`, { signal }),
  },

  admin: {
    users: (signal) => request('/admin/users', { signal }),
    user: (id, signal) => request(`/admin/users/${id}`, { signal }),
    createStaff: (payload) => request('/admin/users', { method: 'POST', body: payload }),
    setStatus: (id, status) =>
      request(`/admin/users/${id}/status`, { method: 'PUT', body: { status } }),
    grantRole: (id, role) =>
      request(`/admin/users/${id}/roles/${role}`, { method: 'PUT' }),
  },
};
