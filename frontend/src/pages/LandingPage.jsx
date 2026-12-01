import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import useReducedMotion from '../hooks/useReducedMotion';
import {
  CategoryList,
  RecentlyAddedRow,
  RecommendationRow,
} from '../components/books/LibraryRows';

/**
 * The public home page.
 *
 * Book data requires sign-in (GET /api/books/** is authenticated), so a visitor
 * sees the brand and what ALORA does - never invented books. Once signed in, the
 * same page shows the real catalogue below the hero.
 */
export default function LandingPage() {
  const { isAuthenticated, loading } = useAuth();
  const reducedMotion = useReducedMotion();

  return (
    <div className="min-h-screen bg-ink">
      {/* ---- Hero ---- */}
      <section className="on-dark relative flex min-h-[82vh] flex-col overflow-hidden bg-ink-deep">
        <div className="absolute inset-0" aria-hidden="true">
          <video
            poster="/alora/poster/library-candlelight.jpg"
            src="/alora/video/library-candlelight-720.mp4"
            autoPlay
            muted
            loop
            playsInline
            disablePictureInPicture
            preload="metadata"
            className={`h-full w-full object-cover ${reducedMotion ? '' : 'animate-slow-push'}`}
            style={{ opacity: 0.5, filter: 'saturate(0.65) sepia(0.25)' }}
          />
          <div className="scene-grade" />
          <div className="absolute inset-0 bg-gradient-to-b from-ink-deep/55 via-ink-deep/40 to-ink-deep" />
        </div>

        <header className="relative z-10 mx-auto flex w-full max-w-[90rem] items-center justify-between
                           px-5 py-6 sm:px-7">
          <span className="brand-mark text-base text-parchment" style={{ textIndent: '0.42em' }}>ALORA</span>
          <Link
            to={isAuthenticated ? '/app' : '/auth'}
            className="font-sans text-xs uppercase tracking-[0.16em] text-mist transition-colors
                       duration-400 hover:text-parchment"
          >
            {isAuthenticated ? 'Open ALORA' : 'Sign in'}
          </Link>
        </header>

        <main className="relative z-10 mx-auto flex w-full max-w-[90rem] flex-1 flex-col justify-center
                         px-5 pb-20 sm:px-7">
          <p className="eyebrow mb-7 animate-fade-up">A modern digital library</p>
          <h1
            className="brand-mark animate-fade-up text-[clamp(3rem,11vw,7.5rem)] leading-none text-parchment"
            style={{ textIndent: '0.42em', marginLeft: '-0.42em', animationDelay: '100ms', animationFillMode: 'both' }}
          >
            ALORA
          </h1>
          <p className="mt-8 animate-fade-up font-display text-[clamp(1.5rem,3.4vw,2.3rem)] italic
                        leading-snug text-parchment/90"
             style={{ animationDelay: '220ms', animationFillMode: 'both' }}>
            Discover. Borrow. Explore.
          </p>
          <p className="mt-5 max-w-md animate-fade-up font-sans text-base leading-relaxed text-mist"
             style={{ animationDelay: '320ms', animationFillMode: 'both' }}>
            Search the collection, borrow real copies from real shelves, and find what to read next.
          </p>
          <div className="mt-10 flex flex-wrap gap-3 animate-fade-up"
               style={{ animationDelay: '420ms', animationFillMode: 'both' }}>
            <Link to="/app/browse" className="btn-primary px-7 py-3">Explore Library</Link>
            {isAuthenticated ? (
              <Link to="/app" className="btn-secondary px-7 py-3">Go to your home</Link>
            ) : (
              <Link to="/auth" className="btn-secondary px-7 py-3">Sign In</Link>
            )}
          </div>
        </main>
      </section>

      {/* ---- Below the hero ---- */}
      {isAuthenticated ? (
        <div className="mx-auto max-w-[90rem] px-5 pb-24 pt-6 sm:px-7">
          <RecentlyAddedRow />
          <RecommendationRow />
          <CategoryList />
        </div>
      ) : !loading && (
        <section className="mx-auto max-w-[90rem] px-5 pb-24 pt-10 sm:px-7" aria-labelledby="what-heading">
          <h2 id="what-heading" className="sr-only">What ALORA does</h2>
          <dl className="grid grid-cols-1 gap-10 border-t border-ink-border/60 pt-12 sm:grid-cols-3">
            {[
              { term: 'Discover', detail: 'Search titles, authors, categories and ISBNs across the whole catalogue.' },
              { term: 'Borrow', detail: 'Borrow a copy that is on the shelf, or reserve a title and be next in line.' },
              { term: 'Explore', detail: 'Recommendations drawn from the books you have actually borrowed.' },
            ].map(({ term, detail }) => (
              <div key={term}>
                <dt className="font-display text-2xl text-parchment">{term}</dt>
                <dd className="mt-2 max-w-xs font-sans text-sm leading-relaxed text-mist">{detail}</dd>
              </div>
            ))}
          </dl>
          <div className="mt-16 flex flex-wrap items-center justify-between gap-5 rounded-md border
                          border-ink-border bg-ink-card px-6 py-6">
            <p className="font-display text-xl text-parchment">The collection opens when you sign in.</p>
            <div className="flex flex-wrap gap-3">
              <Link to="/auth" className="btn-primary">Sign in</Link>
              <Link to="/auth?mode=register" className="btn-ghost">Create an account</Link>
            </div>
          </div>
        </section>
      )}

      <footer className="on-dark border-t border-ink-border bg-ink-deep px-5 py-12 sm:px-7">
        <div className="mx-auto flex max-w-[90rem] flex-wrap items-center justify-between gap-4">
          <p className="brand-mark text-xs text-faint" style={{ textIndent: '0.42em' }}>ALORA</p>
          <p className="font-sans text-xs text-faint">Discover. Borrow. Explore.</p>
        </div>
      </footer>
    </div>
  );
}
