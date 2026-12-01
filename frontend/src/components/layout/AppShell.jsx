import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';

/**
 * The authenticated shell: wordmark, primary navigation, staff Manage menu,
 * account menu, and a sectioned mobile drawer.
 *
 * Navigation is built from the user's roles. That is a courtesy, not a security
 * control - the backend enforces every rule, and a member who types
 * /app/analytics gets a 403 from the API regardless of what renders here.
 */

const PRIMARY = [
  { to: '/app', label: 'Home', end: true },
  { to: '/app/browse', label: 'Library' },
  { to: '/app/recommendations', label: 'Recommendations' },
  { to: '/app/my-library', label: 'My Library' },
];

const MANAGE = [
  { to: '/app/manage/books', label: 'Catalogue', hint: 'Add and edit titles' },
  { to: '/app/manage/copies', label: 'Copies', hint: 'Physical stock and condition' },
  { to: '/app/manage/circulation', label: 'Circulation', hint: 'Loans, returns and fines' },
  { to: '/app/analytics', label: 'Analytics', hint: 'Trends and statistics' },
  { to: '/app/admin/users', label: 'Users', hint: 'Accounts and roles', admin: true },
];

/** Closes a popover on an outside click or Escape. */
function useDismiss(ref, open, close) {
  useEffect(() => {
    if (!open) return undefined;
    const onPointer = (event) => {
      if (ref.current && !ref.current.contains(event.target)) close();
    };
    const onKey = (event) => {
      if (event.key === 'Escape') close();
    };
    document.addEventListener('mousedown', onPointer);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onPointer);
      document.removeEventListener('keydown', onKey);
    };
  }, [ref, open, close]);
}

function roleLabel({ isAdmin, isLibrarian }) {
  if (isAdmin) return 'Administrator';
  if (isLibrarian) return 'Librarian';
  return 'Member';
}

export default function AppShell() {
  const auth = useAuth();
  const { user, isStaff, isAdmin, signOut } = auth;
  const location = useLocation();

  const [drawerOpen, setDrawerOpen] = useState(false);
  const [manageOpen, setManageOpen] = useState(false);
  const [accountOpen, setAccountOpen] = useState(false);
  const manageRef = useRef(null);
  const accountRef = useRef(null);

  useDismiss(manageRef, manageOpen, () => setManageOpen(false));
  useDismiss(accountRef, accountOpen, () => setAccountOpen(false));

  // Close everything on navigation.
  useEffect(() => {
    setDrawerOpen(false);
    setManageOpen(false);
    setAccountOpen(false);
  }, [location.pathname]);

  // Lock page scroll behind the open drawer; Escape closes it.
  useEffect(() => {
    if (!drawerOpen) return undefined;
    document.body.style.overflow = 'hidden';
    const onKey = (event) => event.key === 'Escape' && setDrawerOpen(false);
    document.addEventListener('keydown', onKey);
    return () => {
      document.body.style.overflow = '';
      document.removeEventListener('keydown', onKey);
    };
  }, [drawerOpen]);

  const manageItems = MANAGE.filter((item) => !item.admin || isAdmin);
  const manageActive = manageItems.some((item) => location.pathname.startsWith(item.to));
  const initials = `${user?.firstName?.[0] ?? ''}${user?.lastName?.[0] ?? ''}`.toUpperCase() || '·';

  return (
    <div className="min-h-screen bg-ink">
      <a
        href="#main"
        className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-50
                   focus:rounded-md focus:bg-amber focus:px-4 focus:py-2 focus:font-sans
                   focus:text-sm focus:text-on-accent"
      >
        Skip to content
      </a>

      {/* ---- Top bar ---- */}
      <header className="on-dark sticky top-0 z-40 border-b border-ink-border/70
                         bg-ink-deep/95 backdrop-blur-md">
        <div className="mx-auto flex h-16 max-w-[90rem] items-center gap-6 px-5 sm:px-7">
          <Link to="/app" className="shrink-0 rounded-sm" aria-label="ALORA home">
            <span className="brand-mark text-base text-parchment" style={{ textIndent: '0.42em' }}>
              ALORA
            </span>
          </Link>

          <nav className="hidden items-center gap-1 lg:flex" aria-label="Main">
            {PRIMARY.map((item) => (
              <NavLink key={item.to} to={item.to} end={item.end} className={desktopLink}>
                {({ isActive }) => (
                  <>
                    {item.label}
                    {isActive && <ActiveRule />}
                  </>
                )}
              </NavLink>
            ))}
          </nav>

          <div className="ml-auto flex items-center gap-2">
            {/* ---- Manage (staff) ---- */}
            {isStaff && (
              <div ref={manageRef} className="relative hidden lg:block">
                <button
                  type="button"
                  onClick={() => setManageOpen((open) => !open)}
                  aria-expanded={manageOpen}
                  aria-controls="manage-menu"
                  className={`relative flex items-center gap-1.5 rounded-md px-3 py-2 font-sans
                              text-[0.84rem] transition-colors duration-400 ${
                    manageActive ? 'text-parchment' : 'text-mist hover:text-parchment'
                  }`}
                >
                  Manage
                  <Chevron open={manageOpen} />
                  {manageActive && <ActiveRule />}
                </button>
                {manageOpen && (
                  <div id="manage-menu"
                       className="card absolute right-0 top-12 w-64 p-1.5 animate-fade-up">
                    {manageItems.map((item) => (
                      <NavLink
                        key={item.to}
                        to={item.to}
                        className={({ isActive }) =>
                          `block rounded-md px-3.5 py-2.5 transition-colors duration-400 ${
                            isActive ? 'bg-ink-raised' : 'hover:bg-ink-raised'
                          }`
                        }
                      >
                        <span className="block font-sans text-sm text-parchment">{item.label}</span>
                        <span className="mt-0.5 block font-sans text-xs text-faint">{item.hint}</span>
                      </NavLink>
                    ))}
                  </div>
                )}
              </div>
            )}

            {/* ---- Account ---- */}
            <div ref={accountRef} className="relative">
              <button
                type="button"
                onClick={() => setAccountOpen((open) => !open)}
                aria-expanded={accountOpen}
                aria-controls="account-menu"
                aria-label="Account"
                className="flex items-center gap-2.5 rounded-full border border-ink-border
                           bg-ink-card py-1 pl-1 pr-1 transition-colors duration-400
                           hover:border-amber-deep/60 sm:pr-3"
              >
                <span className="flex h-8 w-8 items-center justify-center rounded-full
                                 bg-walnut font-sans text-[0.7rem] font-semibold text-parchment">
                  {initials}
                </span>
                <span className="hidden max-w-[9rem] truncate font-sans text-xs text-mist sm:block">
                  {user?.firstName}
                </span>
                <span className="hidden text-mist sm:block"><Chevron open={accountOpen} /></span>
              </button>

              {accountOpen && (
                <div id="account-menu"
                     className="card absolute right-0 top-12 w-64 overflow-hidden p-0 animate-fade-up">
                  <div className="border-b border-ink-border px-4 py-3.5">
                    <p className="truncate font-sans text-sm text-parchment">
                      {user?.firstName} {user?.lastName}
                    </p>
                    <p className="mt-0.5 truncate font-sans text-xs text-faint">{user?.email}</p>
                    <p className="eyebrow mt-2.5">{roleLabel(auth)}</p>
                  </div>
                  <Link to="/app/profile"
                        className="block px-4 py-3 font-sans text-sm text-mist transition-colors
                                   duration-400 hover:bg-ink-raised hover:text-parchment">
                    Profile
                  </Link>
                  <button type="button" onClick={signOut}
                          className="block w-full px-4 py-3 text-left font-sans text-sm text-mist
                                     transition-colors duration-400 hover:bg-ink-raised
                                     hover:text-parchment">
                    Sign out
                  </button>
                </div>
              )}
            </div>

            {/* ---- Mobile trigger ---- */}
            <button
              type="button"
              onClick={() => setDrawerOpen((open) => !open)}
              aria-expanded={drawerOpen}
              aria-controls="mobile-nav"
              aria-label={drawerOpen ? 'Close menu' : 'Open menu'}
              className="btn-ghost px-2.5 lg:hidden"
            >
              <svg aria-hidden="true" viewBox="0 0 24 24" className="h-5 w-5" fill="none"
                   stroke="currentColor" strokeWidth="1.6" strokeLinecap="round">
                {drawerOpen
                  ? <path d="M6 6l12 12M18 6L6 18" />
                  : <path d="M4 7h16M4 12h16M4 17h16" />}
              </svg>
            </button>
          </div>
        </div>
      </header>

      {/* ---- Mobile drawer ---- */}
      {drawerOpen && (
        <div className="fixed inset-0 z-30 lg:hidden">
          <button type="button" aria-label="Close menu" onClick={() => setDrawerOpen(false)}
                  className="absolute inset-0 bg-ink-deep/80" />
          <nav
            id="mobile-nav"
            aria-label="Main"
            className="on-dark absolute bottom-0 right-0 top-16 w-[min(20rem,86vw)]
                       overflow-y-auto border-l border-ink-border bg-ink-deep px-3 py-5
                       animate-fade-up"
          >
            <DrawerSection title="Library">
              {PRIMARY.map((item) => (
                <NavLink key={item.to} to={item.to} end={item.end} className={drawerLink}>
                  {item.label}
                </NavLink>
              ))}
            </DrawerSection>

            {isStaff && (
              <DrawerSection title="Manage">
                {manageItems.map((item) => (
                  <NavLink key={item.to} to={item.to} className={drawerLink}>
                    {item.label}
                  </NavLink>
                ))}
              </DrawerSection>
            )}

            <DrawerSection title="Account">
              <NavLink to="/app/profile" className={drawerLink}>Profile</NavLink>
              <button type="button" onClick={signOut}
                      className="block w-full rounded-md px-4 py-3 text-left font-sans text-sm
                                 text-mist transition-colors duration-400 hover:bg-ink-raised
                                 hover:text-parchment">
                Sign out
              </button>
            </DrawerSection>
          </nav>
        </div>
      )}

      <main id="main" className="mx-auto max-w-[90rem] px-5 py-9 sm:px-7 sm:py-12">
        <Outlet />
      </main>

      <footer className="on-dark mt-20 border-t border-ink-border bg-ink-deep px-5 py-12 sm:px-7">
        <div className="mx-auto flex max-w-[90rem] flex-wrap items-center justify-between gap-4">
          <p className="brand-mark text-xs text-faint" style={{ textIndent: '0.42em' }}>ALORA</p>
          <p className="font-sans text-xs text-faint">Discover. Borrow. Explore.</p>
        </div>
      </footer>
    </div>
  );
}

const desktopLink = ({ isActive }) =>
  `relative rounded-md px-3 py-2 font-sans text-[0.84rem] transition-colors duration-400 ${
    isActive ? 'text-parchment' : 'text-mist hover:text-parchment'
  }`;

const drawerLink = ({ isActive }) =>
  `block rounded-md px-4 py-3 font-sans text-sm transition-colors duration-400 ${
    isActive ? 'bg-ink-raised text-parchment' : 'text-mist hover:bg-ink-raised hover:text-parchment'
  }`;

/** A cream hairline under the active item - the only accent in the chrome. */
function ActiveRule() {
  return (
    <span aria-hidden="true"
          className="absolute inset-x-3 -bottom-[13px] h-px bg-amber" />
  );
}

function Chevron({ open }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 12 12" className={`h-3 w-3 transition-transform
         duration-400 ${open ? 'rotate-180' : ''}`} fill="none" stroke="currentColor"
         strokeWidth="1.4">
      <path d="M3 4.5 6 7.5 9 4.5" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

function DrawerSection({ title, children }) {
  return (
    <div className="mb-5 last:mb-0">
      <p className="eyebrow mb-1.5 px-4">{title}</p>
      {children}
    </div>
  );
}
