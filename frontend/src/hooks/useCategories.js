import { api } from '../lib/api';
import useApi from './useApi';

/**
 * Distinct catalogue categories with title counts, most-stocked first.
 *
 * Reads GET /api/categories, which returns the count with each row. An earlier
 * version fetched the WHOLE catalogue (GET /api/books, ~16 KB and growing) and
 * counted categories on the client, on the belief that no categories endpoint
 * existed - it does, and it has since Phase 1.
 *
 * Cached for the session: categories change rarely, and Library and Home both
 * need them.
 *
 * ponytail: the cache goes stale if staff add a category mid-session; drop the
 * module-level cache if that ever matters.
 */
let cache = null;

function loadCategories() {
  if (!cache) {
    // No abort signal: the promise is shared, so one unmounting caller must not
    // cancel it for everyone else.
    cache = api.categories.list()
      .then((categories) =>
        categories
          .map(({ name, bookCount }) => ({ name, count: bookCount ?? 0 }))
          // Most-stocked first, then alphabetical - the order the browse rail
          // and the category list both present.
          .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name)))
      .catch((error) => {
        cache = null; // let the next caller retry
        throw error;
      });
  }
  return cache;
}

export default function useCategories() {
  return useApi(() => loadCategories(), []);
}
