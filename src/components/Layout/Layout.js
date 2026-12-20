import { useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { getCurrentUser, logout, hasRole, isDoctor, isNurse, ROLE_LABELS, listPasswordResetRequests, RESET_REQUESTS_CHANGED } from '../../utils/auth';
import { getActiveEmergencies, getReportsToReview } from '../../utils/emergencyStorage';
import { DATA_CHANGED, SYNC_ERROR, isBackendEnabled } from '../../utils/api';
import { SYNC_EVERY_MS, syncAll } from '../../utils/syncAll';
import {
  DashboardIcon, PatientsIcon, EncounterIcon, PillIcon, AlertIcon,
  ChartIcon, PrinterIcon, LogoutIcon, MenuIcon, CloseIcon, LogoMark,
  CalendarIcon, ArrowRightIcon, KeyIcon, LanguagesIcon,
} from '../Icons';
import './Layout.css';

const STAFF = ['doctor', 'nurse'];

// The Sidebar links. To add a page: add one line here + one <Route> in App.js
// "roles" = who sees the link (the route in App.js blocks the others too).
export const navItems = [
  { to: '/dashboard', label: 'Dashboard', icon: DashboardIcon, roles: STAFF },
  { to: '/portal', label: 'My Portal', icon: DashboardIcon, roles: ['patient'] },
  { to: '/patients', label: 'Patient Records', icon: PatientsIcon, roles: STAFF },
  { to: '/encounter', label: 'Visits', icon: EncounterIcon, roles: STAFF },
  { to: '/sila', label: 'Sila – Interpreter', icon: LanguagesIcon, roles: STAFF },
  { to: '/follow-ups', label: 'Follow-Ups', icon: CalendarIcon, roles: STAFF },
  { to: '/medications', label: 'Medications', icon: PillIcon, roles: STAFF },
  // Room logins of the guests: password requests, new guests, check-out
  { to: '/guest-accounts', label: 'Guest Accounts', icon: KeyIcon, roles: STAFF },
  // Doctor receives, nurse reports and reviews, patient reports
  { to: '/emergency', label: 'Emergencies', labels: { patient: 'Report emergency' }, icon: AlertIcon },
  { to: '/statistics', label: 'Monthly Statistics', icon: ChartIcon, roles: ['doctor'] },
  { to: '/patient-intake', label: 'Patient Intake Form', icon: PrinterIcon, roles: STAFF },
];

const THEME_KEY = 'resortClinicTheme';

/**
 * Day / Night shift theme of the design system, remembered on this computer.
 * Night shift is for the doctor and nurse only: patients always see the Day colours
 * (they have no Night shift button, so a staff choice on the same computer must not reach them).
 */
function useTheme(allowNight) {
  const [theme, setTheme] = useState(() => localStorage.getItem(THEME_KEY) || 'light');
  useEffect(() => {
    document.documentElement.dataset.theme = allowNight ? theme : 'light';
    if (allowNight) localStorage.setItem(THEME_KEY, theme);
  }, [theme, allowNight]);
  return [theme, () => setTheme((t) => (t === 'dark' ? 'light' : 'dark'))];
}

const initials = (name = '') =>
  name.replace(/^(Dr\.|Nurse)\s*/i, '').split(' ').map((w) => w[0]).slice(0, 2).join('');

/** Keeps a list from the emergency store up to date (same tab, other tabs, every 5 s). */
function useLiveList(read) {
  const [list, setList] = useState(read);
  useEffect(() => {
    const refresh = () => setList(read());
    window.addEventListener('emergency-alerts-changed', refresh); // same tab
    window.addEventListener('storage', refresh);                  // other tabs / the nurse's window
    const timer = setInterval(refresh, 5000);
    return () => {
      window.removeEventListener('emergency-alerts-changed', refresh);
      window.removeEventListener('storage', refresh);
      clearInterval(timer);
    };
  }, [read]);
  return list;
}

/** Nurse only: patient reports waiting for her decision, on EVERY page. */
/** Sidebar count (design system): red for the doctor's active emergencies, sun for the nurse's reports to review. */
function EmergencyCount({ role }) {
  const active = useLiveList(getActiveEmergencies);
  const waiting = useLiveList(getReportsToReview);
  if (role === 'doctor' && active.length) {
    return <span className="nav-count is-alarm" aria-label={`${active.length} active`}>{active.length}</span>;
  }
  if (role === 'nurse' && waiting.length) {
    return <span className="nav-count" aria-label={`${waiting.length} to review`}>{waiting.length}</span>;
  }
  return null;
}

/** Number of "Forgot password" requests waiting for this doctor / nurse (checked every 10 s). */
function useResetRequestCount() {
  const [count, setCount] = useState(0);
  useEffect(() => {
    let alive = true;
    const refresh = async () => {
      const list = await listPasswordResetRequests();
      if (alive) setCount(list.length);
    };
    refresh();
    window.addEventListener('storage', refresh);
    window.addEventListener(RESET_REQUESTS_CHANGED, refresh);
    const timer = setInterval(refresh, 10000);
    return () => {
      alive = false;
      window.removeEventListener('storage', refresh);
      window.removeEventListener(RESET_REQUESTS_CHANGED, refresh);
      clearInterval(timer);
    };
  }, []);
  return count;
}

/** Count next to "Guest Accounts" in the menu. */
function ResetRequestsCount() {
  const count = useResetRequestCount();
  return count ? <span className="nav-count" aria-label={`${count} password requests`}>{count}</span> : null;
}

/** Key pill in the top bar that leads to the Guest Accounts page, where the temporary password is given. */
function ResetRequestsBadge() {
  const count = useResetRequestCount();
  if (!count) return null;
  return (
    <Link to="/guest-accounts" className="btn btn-sun btn-sm reset-badge"
          title="Forgot-password requests waiting for you">
      <KeyIcon size={16} />
      <span>{count} password request{count === 1 ? '' : 's'}</span>
    </Link>
  );
}

function ReviewBanner() {
  const waiting = useLiveList(getReportsToReview);
  if (waiting.length === 0) return null;
  const oldest = waiting[0];
  return (
    <Link to="/emergency" className="emergency-banner-global is-review" role="alert">
      <AlertIcon size={20} />
      <span>
        <strong>{waiting.length} patient emergency report{waiting.length === 1 ? '' : 's'} to review</strong>
        {' · '}{oldest.type} at {oldest.location} – approve it for the doctor or give advice
      </span>
      <ArrowRightIcon size={16} />
    </Link>
  );
}

/** Doctor only: a red banner on EVERY page while an emergency sent to him is not completed. */
function ActiveEmergencyBanner() {
  const active = useLiveList(getActiveEmergencies);
  if (active.length === 0) return null;
  const newest = active[0];
  return (
    <Link to="/emergency" className="emergency-banner-global" role="alert">
      <AlertIcon size={20} />
      <span>
        <strong>{active.length} active emergenc{active.length === 1 ? 'y' : 'ies'}</strong>
        {' · '}{newest.type} at {newest.location} ({newest.status})
        {newest.reportedByPatient && ' · reported by patient'}
      </span>
      <ArrowRightIcon size={16} />
    </Link>
  );
}

/**
 * Backend on: load everything this user may see from the database now and every 10 seconds.
 * Returns the last error ("Cannot reach the server…") until loading works again.
 */
function useDatabaseSync(role) {
  const [error, setError] = useState('');
  useEffect(() => {
    if (!isBackendEnabled() || !role) return undefined;
    const failed = (e) => setError(e.detail || 'The data could not be loaded.');
    const loaded = () => setError('');
    window.addEventListener(SYNC_ERROR, failed);
    window.addEventListener(DATA_CHANGED, loaded);
    syncAll(role);
    const timer = setInterval(() => syncAll(role), SYNC_EVERY_MS);
    return () => {
      clearInterval(timer);
      window.removeEventListener(SYNC_ERROR, failed);
      window.removeEventListener(DATA_CHANGED, loaded);
    };
  }, [role]);
  return error;
}

function Layout() {
  const [menuOpen, setMenuOpen] = useState(false);
  const [theme, toggleTheme] = useTheme(hasRole('doctor', 'nurse'));
  const user = getCurrentUser();
  const navigate = useNavigate();
  const location = useLocation();
  const syncError = useDatabaseSync(user?.role);

  // Items without "roles" are for everyone; others only for those roles
  const visibleItems = navItems.filter((item) => !item.roles || hasRole(...item.roles));
  const current = navItems.find((item) => location.pathname.startsWith(item.to));

  const handleLogout = () => {
    logout();
    navigate('/login', { replace: true });
  };

  return (
    <div className="layout">
      {/* ---------- Sidebar ---------- */}
      <aside className={`sidebar ${menuOpen ? 'open' : ''}`}>
        <div className="sidebar-brand">
          <span className="brand-logo"><LogoMark size={36} /></span>
          <div>
            <strong>Resort Clinic</strong>
            <small>Clinical Information System</small>
          </div>
          <button className="sidebar-close" onClick={() => setMenuOpen(false)} aria-label="Close menu">
            <CloseIcon />
          </button>
        </div>

        <nav className="sidebar-nav">
          <span className="nav-heading">Menu</span>
          {visibleItems.map(({ to, label, labels, icon: Icon }) => (
            <NavLink
              key={to}
              to={to}
              className={({ isActive }) =>
                `nav-link ${isActive ? 'active' : ''} ${to === '/emergency' ? 'nav-emergency' : ''}`
              }
              onClick={() => setMenuOpen(false)}
            >
              <Icon size={19} />
              <span>{labels?.[user?.role] || label}</span>
              {to === '/emergency' && <EmergencyCount role={user?.role} />}
              {to === '/guest-accounts' && <ResetRequestsCount />}
            </NavLink>
          ))}
        </nav>

        <div className="sidebar-user">
          <div className="avatar">{initials(user?.name)}</div>
          <div className="user-info">
            <strong>{user?.name}</strong>
            <small>{ROLE_LABELS[user?.role] || ''}</small>
          </div>
          <Link className="icon-btn" to="/change-password" title="Change password" aria-label="Change password">
            <KeyIcon size={18} />
          </Link>
          <button className="icon-btn" onClick={handleLogout} title="Log out" aria-label="Log out">
            <LogoutIcon size={18} />
          </button>
        </div>
      </aside>

      {menuOpen && <div className="sidebar-backdrop" onClick={() => setMenuOpen(false)} />}

      {/* ---------- Main area ---------- */}
      <div className="main">
        <header className="topbar">
          <button className="icon-btn menu-btn" onClick={() => setMenuOpen(true)} aria-label="Open menu">
            <MenuIcon />
          </button>
          <h1 className="topbar-title">{location.pathname === '/change-password' ? 'Change password'
            : current?.labels?.[user?.role] || current?.label || 'Resort Clinic'}</h1>
          <div className="topbar-actions">
            <span className="topbar-date">
              {new Date().toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' })}
            </span>
            {hasRole('doctor', 'nurse') && <ResetRequestsBadge />}
            {hasRole('doctor', 'nurse') && (
              <button type="button" className="btn btn-outline btn-sm theme-toggle" onClick={toggleTheme}
                      aria-pressed={theme === 'dark'} title="Night shift: dark colours for the night">
                {theme === 'dark' ? 'Day' : 'Night shift'}
              </button>
            )}
            <button className="btn btn-danger btn-sm" onClick={() => navigate('/emergency')}>
              <AlertIcon size={16} />
              <span className="hide-sm">Emergency</span>
            </button>
          </div>
        </header>

        {isDoctor() && location.pathname !== '/emergency' && <ActiveEmergencyBanner />}
        {isNurse() && location.pathname !== '/emergency' && <ReviewBanner />}

        {syncError && (
          <p className="sync-error-banner" role="alert">
            <AlertIcon size={16} /> Not connected to the database: {syncError} The page shows the last loaded data.
          </p>
        )}

        <main className="content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}

export default Layout;
