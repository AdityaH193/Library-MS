import { useCallback, useEffect, useRef, useState } from 'react';

/**
 * Runs an API call and tracks loading, data and error.
 *
 * Every page needs the same four things - fetch on mount, show a loader, show
 * an error, allow a retry - and writing that by hand fourteen times guarantees
 * that some page forgets to abort on unmount or leaves a stale error on screen.
 *
 * The AbortController matters: navigating away mid-request otherwise resolves
 * into an unmounted component, which React warns about and which can show one
 * page's data on another.
 *
 * @param {Function} call    receives an AbortSignal, returns a promise
 * @param {Array}    deps    re-runs when these change
 * @param {object}   options `{ skip }` to defer (e.g. until a role is known)
 */
export default function useApi(call, deps = [], { skip = false } = {}) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(!skip);
  const [reloadToken, setReloadToken] = useState(0);
  const callRef = useRef(call);
  callRef.current = call;

  useEffect(() => {
    if (skip) {
      setLoading(false);
      return undefined;
    }
    const controller = new AbortController();
    let active = true;

    setLoading(true);
    setError(null);

    callRef.current(controller.signal)
      .then((result) => {
        if (active) setData(result);
      })
      .catch((cause) => {
        // An abort is the expected result of navigation, not a failure.
        if (active && cause?.name !== 'AbortError') setError(cause);
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
      controller.abort();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, reloadToken, skip]);

  const reload = useCallback(() => setReloadToken((token) => token + 1), []);

  return { data, error, loading, reload, setData };
}

/**
 * Wraps a mutating call (borrow, return, pay) with pending and error state.
 *
 * Returns `run`, which resolves to `{ ok, data, error }` rather than throwing -
 * so a click handler can branch without a try/catch in every component.
 */
export function useMutation(mutate) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState(null);

  const run = useCallback(
    async (...args) => {
      setPending(true);
      setError(null);
      try {
        const data = await mutate(...args);
        return { ok: true, data };
      } catch (cause) {
        setError(cause);
        return { ok: false, error: cause };
      } finally {
        setPending(false);
      }
    },
    [mutate],
  );

  return { run, pending, error, clearError: () => setError(null) };
}
