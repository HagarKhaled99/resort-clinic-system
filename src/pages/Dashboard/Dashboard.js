import { Link, useNavigate } from 'react-router-dom';
import { getCurrentUser, isDoctor, isNurse } from '../../utils/auth';
import { todayISO } from '../../data/mockData';
import { getPatient } from '../../utils/patientStore';
import { getEncountersOnDate } from '../../utils/encounterStore';
import { getFollowUps, displayStatus } from '../../utils/followUpStore';
import { getMedicationAlerts } from '../../utils/medicationStore';
import { getEmergencyAlerts, getReportsToReview, isActive, isForDoctor } from '../../utils/emergencyStorage';
import {
  EncounterIcon, CalendarIcon, PillIcon, AlertIcon, PlusIcon,
  ClockIcon, PinIcon, ArrowRightIcon, PatientsIcon,
} from '../../components/Icons';
import PasswordResetRequests from '../../components/PasswordResetRequests/PasswordResetRequests';
import './Dashboard.css';
import useClinicData from '../../utils/useClinicData';

const daysFromToday = (iso) => Math.round((new Date(iso) - new Date(todayISO())) / 86400000);

const greeting = () => {
  const h = new Date().getHours();
  if (h < 12) return 'Good morning';
  if (h < 18) return 'Good afternoon';
  return 'Good evening';
};

const alertTone = { Expired: 'danger', 'Expiring Soon': 'warning', 'Low Stock': 'warning' };
const visitBadge = { Completed: 'success', 'In progress': 'info', Waiting: 'warning' };

/**
 * One screen with what needs attention now (owner: Hagar).
 * Every number comes from the shared stores – the same data as the other pages,
 * never a separate copy (TA comment 9). With the backend on, the stores hold the database data (syncAll).
 */
function Dashboard() {
  useClinicData(); // backend on: draw again when new data arrives from the database
  const navigate = useNavigate();
  const user = getCurrentUser();
  const today = todayISO();

  const todaysVisits = getEncountersOnDate(today);
  const followUps = getFollowUps();
  const todaysFollowUps = followUps.filter((f) => displayStatus(f) === 'Today');
  const overdueFollowUps = followUps.filter((f) => displayStatus(f) === 'Overdue');
  const pendingRequests = followUps.filter((f) => f.status === 'Requested');
  const medAlerts = getMedicationAlerts();
  // The doctor only sees what was sent to him; the nurse also sees patient reports waiting for her
  const alerts = isDoctor() ? getEmergencyAlerts().filter(isForDoctor) : getEmergencyAlerts();
  const activeEmergencies = alerts.filter(isActive);
  const reportsToReview = isNurse() ? getReportsToReview() : [];

  const stats = [
    { label: "Today's visits", value: todaysVisits.length, hint: `${todaysVisits.filter((v) => v.status !== 'Completed').length} still open`, icon: EncounterIcon, tone: 'teal', to: '/encounter' },
    { label: 'Follow-ups today', value: todaysFollowUps.length, hint: `${overdueFollowUps.length} overdue`, icon: CalendarIcon, tone: 'blue', to: '/follow-ups?tab=Today' },
    { label: 'Medication alerts', value: medAlerts.length, hint: `${medAlerts.filter((m) => m.status === 'Expired').length} expired`, icon: PillIcon, tone: 'amber', to: '/medications' },
    isNurse()
      ? { label: 'Reports to review', value: reportsToReview.length, hint: `${activeEmergencies.length} active with the doctor`, icon: AlertIcon, tone: 'red', to: '/emergency' }
      : { label: 'Active emergencies', value: activeEmergencies.length, hint: activeEmergencies.length ? 'Needs attention' : 'All clear', icon: AlertIcon, tone: 'red', to: '/emergency' },
  ];

  const followUpRow = (f) => {
    const p = getPatient(f.patientId);
    const leaving = p?.departureDate ? daysFromToday(p.departureDate) : null;
    return (
      <li key={f.id} className="list-row">
        <span className="time-chip">{displayStatus(f) === 'Overdue' ? f.date.slice(5) : f.time}</span>
        <div className="row-main">
          <strong>{p?.name || 'Unknown patient'}</strong>
          <span>Room {p?.room} · {f.reason}</span>
          {leaving !== null && leaving <= 1 && (
            <span className="badge badge-warning row-badge">
              {leaving <= 0 ? 'Checks out today' : 'Checks out tomorrow'}
            </span>
          )}
        </div>
        {displayStatus(f) === 'Overdue' && <span className="badge badge-danger">Overdue</span>}
      </li>
    );
  };

  return (
    <div className="dashboard">
      <section className="dash-welcome">
        <div>
          <h2>{greeting()}, {user?.name?.split(' ').slice(0, 2).join(' ')}</h2>
          <p>Here is what needs attention in the clinic today.</p>
        </div>
        <div className="dash-actions">
          <button className="btn btn-outline" onClick={() => navigate('/patients')}>
            <PlusIcon size={17} /> New patient
          </button>
          {isDoctor() && (
            <button className="btn btn-primary" onClick={() => navigate('/encounter')}>
              <EncounterIcon size={17} /> New visit
            </button>
          )}
        </div>
      </section>

      {/* "Forgot password" requests – only shown when one is waiting */}
      <PasswordResetRequests />

      {/* Stat cards */}
      <section className="stat-grid">
        {stats.map(({ label, value, hint, icon: Icon, tone, to }) => (
          <Link to={to} key={label} className={`card stat-card tone-${tone}`}>
            <span className="stat-icon"><Icon size={20} /></span>
            <div>
              <span className="stat-value">{value}</span>
              <span className="stat-label">{label}</span>
              <span className="stat-hint">{hint}</span>
            </div>
          </Link>
        ))}
      </section>

      <section className="dash-grid">
        {/* Nurse: appointment requests from the patient portal */}
        {isNurse() && (
          <article className="card panel">
            <header className="panel-head">
              <h3><CalendarIcon size={18} /> Appointment requests</h3>
              <Link to="/follow-ups?tab=Requested" className="panel-link">Confirm / decline</Link>
            </header>
            {pendingRequests.length === 0 ? (
              <p className="empty">No requests waiting.</p>
            ) : (
              <ul className="list">
                {pendingRequests.map((f) => {
                  const p = getPatient(f.patientId);
                  return (
                    <li key={f.id} className="list-row">
                      <span className="time-chip">{f.time}</span>
                      <div className="row-main">
                        <strong>{p?.name || 'Unknown patient'}</strong>
                        <span>{f.date} · {f.reason}</span>
                      </div>
                      <span className="badge badge-warning">Requested</span>
                    </li>
                  );
                })}
              </ul>
            )}
          </article>
        )}

        {/* Today's and overdue follow-ups */}
        <article className="card panel">
          <header className="panel-head">
            <h3><CalendarIcon size={18} /> Follow-ups today &amp; overdue</h3>
            <Link to="/follow-ups" className="panel-link">View all</Link>
          </header>
          {todaysFollowUps.length + overdueFollowUps.length === 0 ? (
            <p className="empty">No follow-ups for today.</p>
          ) : (
            <ul className="list">
              {overdueFollowUps.map(followUpRow)}
              {todaysFollowUps.map(followUpRow)}
            </ul>
          )}
        </article>

        {/* Medication alerts – the same inventory as the Medications page */}
        <article className="card panel">
          <header className="panel-head">
            <h3><PillIcon size={18} /> Medication alerts</h3>
            <Link to="/medications" className="panel-link">Inventory</Link>
          </header>
          {medAlerts.length === 0 ? (
            <p className="empty">All medications are in stock and valid.</p>
          ) : (
            <ul className="list">
              {medAlerts.map((m) => (
                <li key={m.id} className="list-row">
                  <span className={`dot dot-${alertTone[m.status]}`} />
                  <div className="row-main">
                    <strong>{m.name}</strong>
                    <span>{m.quantity} units · batch {m.batch} · exp. {m.expiry}</span>
                  </div>
                  <span className={`badge badge-${alertTone[m.status]}`}>{m.status}</span>
                </li>
              ))}
            </ul>
          )}
        </article>

        {/* Emergency alerts */}
        <article className="card panel panel-emergency">
          <header className="panel-head">
            <h3><AlertIcon size={18} /> Emergency alerts</h3>
            <Link to="/emergency" className="panel-link">All alerts</Link>
          </header>
          <ul className="list">
            {alerts.slice(0, 3).map((a) => (
              <li key={a.id} className="list-row align-start">
                <span className={`dot dot-${isActive(a) ? 'danger' : 'success'}`} />
                <div className="row-main">
                  <strong>{a.type}</strong>
                  <span className="meta">
                    <PinIcon size={13} /> {a.location}
                    <ClockIcon size={13} /> {a.date === today ? a.time : `${a.date} ${a.time}`}
                  </span>
                </div>
                <span className={`badge badge-${isActive(a) ? 'danger' : 'success'}`}>{a.status}</span>
              </li>
            ))}
          </ul>
          <button className="btn btn-danger panel-btn" onClick={() => navigate('/emergency')}>
            <AlertIcon size={16} /> {isDoctor() ? 'Open emergency cases' : 'Send emergency alert'}
            <ArrowRightIcon size={16} />
          </button>
        </article>

        {/* Today's visits */}
        <article className="card panel panel-wide">
          <header className="panel-head">
            <h3><PatientsIcon size={18} /> Today's visits</h3>
            <Link to="/patients" className="panel-link">Patient records</Link>
          </header>
          {todaysVisits.length === 0 ? (
            <p className="empty">No visits yet today.</p>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr><th>Time</th><th>Patient</th><th>Room</th><th>Complaint</th><th>Classification</th><th>Status</th></tr>
                </thead>
                <tbody>
                  {todaysVisits.map((v) => {
                    const p = getPatient(v.patientId);
                    return (
                      <tr key={v.id}>
                        <td className="muted">{v.time}</td>
                        <td><strong>{p?.name}</strong><span className="sub">{p?.nationality}</span></td>
                        <td>{p?.room}</td>
                        <td>{v.complaint}</td>
                        <td><span className="badge badge-muted">{v.classification}</span></td>
                        <td><span className={`badge badge-${visitBadge[v.status] || 'muted'}`}>{v.status}</span></td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </article>
      </section>
    </div>
  );
}

export default Dashboard;
