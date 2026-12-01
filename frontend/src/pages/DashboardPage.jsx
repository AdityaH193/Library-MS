import { useAuth } from '../context/AuthContext';
import MemberHome from './dashboards/MemberHome';
import LibrarianDashboard from './dashboards/LibrarianDashboard';
import AdminDashboard from './dashboards/AdminDashboard';

/**
 * /app - one route, three first screens.
 *
 * Roles are additive (an admin also holds MEMBER), so the most privileged role
 * decides. Each dashboard only requests what its role may read, so no screen
 * makes a call that would 403. Staff reach their own loans through My Library.
 */
export default function DashboardPage() {
  const { isAdmin, isLibrarian } = useAuth();
  if (isAdmin) return <AdminDashboard />;
  if (isLibrarian) return <LibrarianDashboard />;
  return <MemberHome />;
}
