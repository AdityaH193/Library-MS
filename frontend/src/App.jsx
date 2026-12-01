import { Navigate, Route, Routes } from 'react-router-dom';
import { useAuth } from './context/AuthContext';
import { PageLoading } from './components/ui/primitives';
import AppShell from './components/layout/AppShell';

import LandingPage from './pages/LandingPage';
import AuthPage from './pages/AuthPage';
import DashboardPage from './pages/DashboardPage';
import BrowsePage from './pages/BrowsePage';
import BookDetailPage from './pages/BookDetailPage';
import RecommendationsPage from './pages/RecommendationsPage';
import MyLibraryPage from './pages/MyLibraryPage';
import ProfilePage from './pages/ProfilePage';
import ManageBooksPage from './pages/manage/ManageBooksPage';
import ManageCopiesPage from './pages/manage/ManageCopiesPage';
import CirculationPage from './pages/manage/CirculationPage';
import AnalyticsPage from './pages/AnalyticsPage';
import ManageUsersPage from './pages/admin/ManageUsersPage';

/**
 * Routing and route guards.
 *
 * The guards below control what the app RENDERS, never what a user may do. Every
 * privileged call is authorised server-side by Spring Security, so a member who
 * navigates directly to /app/analytics reaches the component and then receives a
 * 403 from the API, which the page surfaces as "Not permitted". Guarding here is
 * a courtesy that avoids that dead end - it is not the security boundary.
 */

/** Requires a signed-in user. */
function RequireAuth({ children }) {
  const { isAuthenticated, loading } = useAuth();

  // A restored token is still being verified. Redirecting now would bounce a
  // legitimately signed-in user to the login screen on every refresh.
  if (loading) return <PageLoading label="Opening ALORA" />;
  if (!isAuthenticated) return <Navigate to="/auth" replace />;
  return children;
}

/** Requires one of the given roles, in addition to being signed in. */
function RequireRole({ roles, children }) {
  const { isAuthenticated, loading, roles: userRoles } = useAuth();

  if (loading) return <PageLoading label="Checking access" />;
  if (!isAuthenticated) return <Navigate to="/auth" replace />;
  if (!roles.some((role) => userRoles.includes(role))) {
    // Back to the dashboard rather than a bare 403 page: the user is signed in
    // and there is somewhere useful to send them.
    return <Navigate to="/app" replace />;
  }
  return children;
}

const STAFF = ['LIBRARIAN', 'ADMIN'];

export default function App() {
  return (
    <Routes>
      {/* ---- Public ---- */}
      <Route path="/" element={<LandingPage />} />
      <Route path="/auth" element={<AuthPage />} />

      {/* ---- Authenticated application ---- */}
      <Route
        path="/app"
        element={
          <RequireAuth>
            <AppShell />
          </RequireAuth>
        }
      >
        <Route index element={<DashboardPage />} />
        <Route path="browse" element={<BrowsePage />} />
        <Route path="books/:id" element={<BookDetailPage />} />
        <Route path="recommendations" element={<RecommendationsPage />} />
        <Route path="my-library" element={<MyLibraryPage />} />
        {/* Former standalone pages, kept as redirects so existing links still land. */}
        <Route path="loans" element={<Navigate to="/app/my-library?tab=borrowed" replace />} />
        <Route path="reservations" element={<Navigate to="/app/my-library?tab=reservations" replace />} />
        <Route path="fines" element={<Navigate to="/app/my-library?tab=fines" replace />} />
        <Route path="profile" element={<ProfilePage />} />

        {/* Staff */}
        <Route
          path="manage/books"
          element={<RequireRole roles={STAFF}><ManageBooksPage /></RequireRole>}
        />
        <Route
          path="manage/copies"
          element={<RequireRole roles={STAFF}><ManageCopiesPage /></RequireRole>}
        />
        <Route
          path="manage/circulation"
          element={<RequireRole roles={STAFF}><CirculationPage /></RequireRole>}
        />
        <Route
          path="analytics"
          element={<RequireRole roles={STAFF}><AnalyticsPage /></RequireRole>}
        />

        {/* Admin only */}
        <Route
          path="admin/users"
          element={<RequireRole roles={['ADMIN']}><ManageUsersPage /></RequireRole>}
        />
      </Route>

      {/* Unknown paths go home rather than to a dead end. */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
