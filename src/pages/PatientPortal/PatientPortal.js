import { useCallback, useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import MyIntakeForm from './MyIntakeForm';
import HealthChat from './HealthChat';
import IdentityGate from './IdentityGate';
import { HEALTH_CHAT_TEXT } from './healthChatText';
import { intakeTranslations } from '../../data/intakeTranslations';
import { getCurrentUser } from '../../utils/auth';
import { setActingPatient } from '../../utils/api';
import { forgetIdentity, loadRoomGuests, needsIdentity, roomGuestsNow, startClinicFor } from '../../utils/roomGuests';
import { getPatient } from '../../utils/patientStore';
import { getFollowUpsForPatient, getMissedToRebook, displayStatus, syncFollowUps } from '../../utils/followUpStore';
import { todayISO } from '../../data/mockData';
import BookAppointmentForm from '../FollowUps/BookAppointmentForm';
import EmergencyReportForm from '../Emergency/EmergencyReportForm';
import MyEmergencyReports from '../Emergency/MyEmergencyReports';
import MyVisitReports from './MyVisitReports';
import BeachScene from '../Login/BeachScene';
import { AlertIcon, CalendarIcon, ChatIcon, ChevronLeftIcon, ClockIcon, EncounterIcon, KeyIcon, UserIcon } from '../../components/Icons';
import { DATE_LOCALE, PORTAL_LANGUAGES, PORTAL_TEXT, savedLanguage, saveLanguage } from './portalText';
import './PatientPortal.css';
import useClinicData from '../../utils/useClinicData';

const statusBadge = {
  Requested: 'warning', Upcoming: 'info', Today: 'info', Overdue: 'danger',
  Completed: 'success', Missed: 'danger', Declined: 'muted',
};

/** Each screen of the portal has its own address, so the sidebar can open it: /portal/book, /portal/intake … */
export const PORTAL_PATHS = { book: 'book', intake: 'intake', chat: 'health-questions', emergency: 'emergency' };
const SCREEN_OF = Object.fromEntries(Object.entries(PORTAL_PATHS).map(([screen, path]) => [path, screen]));

const dateOf = (iso) => new Date(`${iso}T12:00:00`);

/** The language pills (same languages as the login page; the choice is remembered). */
function LanguagePills({ lang, onChange, label }) {
  return (
    <div className="portal-languages" role="group" aria-label={label}>
      {PORTAL_LANGUAGES.map((l) => (
        <button key={l.code} type="button" className={lang === l.code ? 'active' : ''} aria-pressed={lang === l.code}
                title={l.name} lang={l.code} onClick={() => onChange(l.code)}>
          {l.label}
        </button>
      ))}
    </div>
  );
}

/**
 * Patient portal (owner: Hagar; booking form by Ahmed, emergency form by Salma).
 * Phone-style design (two columns on a laptop): a home screen with two big buttons and
 * "Your appointments"; booking and the emergency report open as their own screen with a back arrow.
 * The patient chooses the language (EN · ع · DE · IT · RU · PL). Missed appointments can be booked again.
 * TA comment 1: a patient can only book an appointment, report an emergency
 * and see their OWN appointments – never other patients or medical notes.
 *
 * A room login is shared by everybody in the room (user feedback, Dec 2026): a mother with her children, two parents and
 * a child… The portal shows them all ("In this room") and everything is done for the person chosen there – a parent
 * books, fills in the intake form or reports an emergency for the child. A guest becomes a clinic patient only when
 * they send something (startClinicFor); before that the clinic does not see them. Employees (phone login): one person.
 */
function PatientPortal() {
  const dataVersion = useClinicData(); // backend on: draw again when new data arrives from the database
  const user = getCurrentUser();
  const [guests, setGuests] = useState(roomGuestsNow); // the people in the room (empty for an employee's phone login)
  const [chosenStay, setChosenStay] = useState(null);
  const reloadGuests = useCallback(() => {
    if (!user?.roomId) return Promise.resolve();
    return loadRoomGuests().then(setGuests).catch(() => {});
  }, [user?.roomId]);
  useEffect(() => { reloadGuests(); }, [reloadGuests, dataVersion]);
  const selected = guests.find((g) => g.stayId === chosenStay) || guests[0] || null;
  // G2: reading needs the chosen person's own PIN (the backend enforces it); a parent's PIN also opens their children
  const [identity, setIdentity] = useState(null); // { stayId, patientId, readable, expiresInMinutes }
  const canRead = !needsIdentity() || !selected || Boolean(identity && (identity.stayId === selected.stayId
    || (selected.patientId != null && identity.readable.includes(selected.patientId))));
  const onVerified = (v) => {
    setIdentity(v);
    syncFollowUps('patient');
    reloadGuests();
  };
  useEffect(() => { // the identity token lasts 30 minutes: ask again after that
    if (!identity) return undefined;
    const timer = setTimeout(() => { forgetIdentity(); setIdentity(null); }, (identity.expiresInMinutes || 30) * 60 * 1000);
    return () => clearTimeout(timer);
  }, [identity]);
  useEffect(() => () => forgetIdentity(), []);
  const patientId = selected ? selected.patientId : user?.patientId;
  const patient = getPatient(patientId);
  // the backend acts for the chosen person of the room (X-Patient-Id)
  useEffect(() => {
    if (user?.roomId) setActingPatient(selected?.patientId ?? null);
  }, [user?.roomId, selected?.patientId]);
  /** Sending something for the chosen person: from now on they are a clinic patient. */
  const resolvePatientId = selected ? async () => {
    const id = await startClinicFor(selected);
    reloadGuests();
    return id;
  } : undefined;
  const forWhom = guests.length > 1 && selected ? t => t.forPerson(selected.name) : () => '';
  const guardianOf = (g) => g?.guardianName || guests.find((x) => x.mainGuest)?.name || '';
  const [lang, setLang] = useState(savedLanguage);
  const navigate = useNavigate();
  const { '*': sub = '' } = useParams();
  const screen = SCREEN_OF[sub.replace(/\/+$/, '')] || ''; // '' (home) | 'book' | 'intake' | 'emergency' | 'chat'
  const [chat, setChat] = useState([]); // the health questions of this visit (not stored)
  const [rebook, setRebook] = useState(null); // the missed appointment booked again
  const [notice, setNotice] = useState('');
  const [, setRefresh] = useState(0);

  const t = PORTAL_TEXT[lang] || PORTAL_TEXT.en;
  const ct = HEALTH_CHAT_TEXT[lang] || HEALTH_CHAT_TEXT.en;
  const locale = DATE_LOCALE[lang] || 'en-GB';
  const dir = lang === 'ar' ? 'rtl' : 'ltr';
  const longDate = (iso) => dateOf(iso).toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'long' });

  // Backend on: the appointments come from the database
  useEffect(() => {
    const refresh = () => setRefresh((n) => n + 1);
    window.addEventListener('follow-ups-changed', refresh);
    syncFollowUps('patient');
    return () => window.removeEventListener('follow-ups-changed', refresh);
  }, []);

  const chooseLanguage = (code) => {
    setLang(code);
    saveLanguage(code);
  };

  const today = todayISO();
  const myAppointments = (patientId == null ? [] : getFollowUpsForPatient(patientId))
    .filter((f) => f.date >= today || f.status === 'Requested')
    .filter((f) => f.status !== 'Missed');
  const missed = patientId == null ? [] : getMissedToRebook(patientId);
  // The next confirmed visit – e.g. the follow-up the doctor planned at the first visit – shown big on the home screen
  const nextVisit = myAppointments.find((f) => f.status === 'Upcoming' && displayStatus(f) !== 'Overdue');
  const firstName = (guests.find((g) => g.mainGuest)?.name || patient?.name || user?.name || '').split(' ')[0];

  const open = (name, missedOne = null) => {
    setNotice('');
    setRebook(missedOne);
    navigate(`/portal/${PORTAL_PATHS[name]}`);
  };
  const home = () => { setRebook(null); navigate('/portal'); };
  // opened from the sidebar: a fresh booking, not the missed one chosen earlier
  useEffect(() => { if (screen !== 'book') setRebook(null); }, [screen]);

  const header = (
    <div className="portal-bar">
      <LanguagePills lang={lang} onChange={chooseLanguage} label={t.language} />
    </div>
  );

  if (screen === 'book') {
    return (
      <div className="portal portal-single" dir={dir} lang={lang}>
        {header}
        <section className="card portal-screen">
          <header className="portal-screen-head">
            <button type="button" className="portal-back" onClick={home} aria-label={t.back}><ChevronLeftIcon /></button>
            <div>
              <h2>{rebook ? t.bookAgain : t.book}</h2>
              {forWhom(t) && <p>{forWhom(t)}</p>}
            </div>
          </header>
          <BookAppointmentForm
            patientId={patientId}
            resolvePatientId={resolvePatientId}
            rebook={rebook}
            text={t.booking}
            locale={locale}
            onBooked={(f) => {
              setNotice(t.requestSent(longDate(f.date), f.time));
              home();
            }}
          />
        </section>
      </div>
    );
  }

  if (screen === 'intake') {
    return (
      <div className="portal portal-single" dir={dir} lang={lang}>
        {header}
        <section className="card portal-screen">
          <header className="portal-screen-head">
            <button type="button" className="portal-back" onClick={home} aria-label={t.back}><ChevronLeftIcon /></button>
            <div>
              <h2>{intakeTranslations[lang]?.title || intakeTranslations.en.title}</h2>
              {forWhom(t) && <p>{forWhom(t)}</p>}
            </div>
          </header>
          <MyIntakeForm key={`${lang}-${selected?.stayId ?? ''}`} patientId={patientId} guest={selected} lang={lang}
                        resolvePatientId={resolvePatientId}
                        note={selected?.child ? t.filledBy(guardianOf(selected), selected.name) : ''}
                        defaultSex={(patient?.gender || selected?.gender || '').toLowerCase()} />
        </section>
      </div>
    );
  }

  if (screen === 'chat') {
    return (
      <div className="portal portal-single" dir={dir} lang={lang}>
        {header}
        <section className="card portal-screen">
          <header className="portal-screen-head">
            <button type="button" className="portal-back" onClick={home} aria-label={t.back}><ChevronLeftIcon /></button>
            <div>
              <h2>{ct.title}</h2>
              <p>{ct.hint}</p>
            </div>
          </header>
          <HealthChat text={ct} lang={lang} messages={chat} setMessages={setChat}
                      onBook={() => open('book')} onEmergency={() => open('emergency')}
                      bookLabel={t.book} emergencyLabel={t.emergency} />
        </section>
      </div>
    );
  }

  if (screen === 'emergency') {
    return (
      <div className="portal portal-single" dir={dir} lang={lang}>
        {header}
        <section className="card portal-screen">
          <header className="portal-screen-head is-danger">
            <button type="button" className="portal-back" onClick={home} aria-label={t.back}><ChevronLeftIcon /></button>
            <div>
              <h2>{t.emergency}</h2>
              <p>{forWhom(t) ? `${forWhom(t)} · ` : ''}{t.emergencyNote}</p>
            </div>
          </header>
          <EmergencyReportForm
            reporter={{ name: selected?.name || user?.name, role: 'patient', patientId }}
            resolvePatientId={resolvePatientId}
            showPhone
            text={t.form}
            submitLabel={t.sendToDoctor}
            onSent={() => setRefresh((n) => n + 1)}
          />
        </section>
      </div>
    );
  }

  return (
    <div className="portal" dir={dir} lang={lang}>
      {header}

      <div className="portal-columns">
        {/* ---------- Left (laptop) / top (phone): greeting and the two big buttons ---------- */}
        <div className="portal-main">
          <section className="portal-hero">
            <BeachScene />
            <div className="portal-hero-card">
              {user?.roomId && (
                <p className="portal-room">
                  <KeyIcon size={14} /> {t.room} <code>{user.roomId}</code>
                  {patient?.placeOfStay && <span> · {patient.placeOfStay}</span>}
                </p>
              )}
              <h2>{t.hello(firstName)}</h2>
            </div>
          </section>

          {guests.length > 1 && (
            <section className="portal-people" aria-label={t.people}>
              <h3>{t.people} <span className="portal-people-count">{guests.length}</span></h3>
              <p className="portal-people-hint">{t.whoFor}</p>
              <div className="portal-people-list" role="group" aria-label={t.whoFor}>
                {guests.map((g) => (
                  <button key={g.stayId} type="button" aria-pressed={g === selected}
                          className={`portal-person${g === selected ? ' is-on' : ''}${g.child ? ' is-child' : ''}`}
                          onClick={() => { setChosenStay(g.stayId); setNotice(''); }}>
                    <UserIcon size={18} />
                    <span>
                      <strong>{g.name}</strong>
                      <small>{g.child ? t.withParent(guardianOf(g)) : g.dateOfBirth}</small>
                    </span>
                    {g.child && <span className="badge badge-info">{t.child}</span>}
                  </button>
                ))}
              </div>
            </section>
          )}

          {canRead && nextVisit && (
            <section className="portal-next" aria-label={t.nextVisit}>
              <span className="portal-date" aria-hidden="true">
                <small>{dateOf(nextVisit.date).toLocaleDateString(locale, { weekday: 'short' })}</small>
                <strong>{dateOf(nextVisit.date).getDate()}</strong>
              </span>
              <div>
                <h3>
                  {t.nextVisit}
                  {displayStatus(nextVisit) === 'Today' && <span className="badge badge-info">{t.status.Today}</span>}
                </h3>
                <p className="portal-next-when"><ClockIcon size={15} /> {longDate(nextVisit.date)} · {nextVisit.time}</p>
                <p className="portal-next-reason">{nextVisit.reason}</p>
                <small>{nextVisit.source === 'PATIENT_BOOKING' ? t.nextVisitConfirmed : t.nextVisitPlanned}</small>
              </div>
            </section>
          )}

          <section className="portal-actions">
            <button type="button" className="portal-action" onClick={() => open('book')}>
              <CalendarIcon size={26} />
              <span>
                <strong>{t.book}</strong>
                <small>{t.bookHint}</small>
              </span>
            </button>
            <button type="button" className="portal-action" onClick={() => open('intake')}>
              <EncounterIcon size={26} />
              <span>
                <strong>{intakeTranslations[lang]?.title || intakeTranslations.en.title}</strong>
                <small>{intakeTranslations[lang]?.instruction || intakeTranslations.en.instruction}</small>
              </span>
            </button>
            <button type="button" className="portal-action is-chat" onClick={() => open('chat')}>
              <ChatIcon size={26} />
              <span>
                <strong>{ct.title}</strong>
                <small>{ct.hint}</small>
              </span>
            </button>
            <button type="button" className="portal-action is-danger" onClick={() => open('emergency')}>
              <AlertIcon size={26} />
              <span>
                <strong>{t.emergency}</strong>
                <small>{t.emergencyHint}</small>
              </span>
            </button>
          </section>

          {notice && <p className="portal-notice" role="status">{notice}</p>}
        </div>

        {/* ---------- Right (laptop) / below (phone): appointments and reports ---------- */}
        <div className="portal-side">
          {!canRead && <IdentityGate key={selected.stayId} guest={selected} lang={lang} onVerified={onVerified} />}
          {canRead && missed.length > 0 && (
            <section className="portal-list portal-missed">
              <h3>{t.missedTitle}</h3>
              <p className="portal-missed-text">{t.missedText}</p>
              <ul>
                {missed.map((f) => (
                  <li key={f.id} className="portal-appt is-missed">
                    <span className="portal-date is-missed" aria-label={longDate(f.date)}>
                      <small>{dateOf(f.date).toLocaleDateString(locale, { weekday: 'short' })}</small>
                      <strong>{dateOf(f.date).getDate()}</strong>
                    </span>
                    <span className="portal-appt-text">
                      <strong>{f.time} · {f.reason}</strong>
                      <small>{t.status.Missed}</small>
                    </span>
                    <button type="button" className="btn btn-primary btn-sm" onClick={() => open('book', f)}>
                      {t.bookAgain}
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          )}

          {canRead && (
          <section className="portal-list">
            <h3>{t.yourAppointments}</h3>
            {myAppointments.length === 0 ? (
              <p className="portal-empty">{t.noAppointments}</p>
            ) : (
              <ul>
                {myAppointments.map((f) => {
                  const status = displayStatus(f);
                  const waiting = status === 'Requested';
                  return (
                    <li key={f.id} className="portal-appt">
                      <span className={`portal-date${waiting ? ' is-waiting' : ''}`} aria-label={longDate(f.date)}>
                        <small>{dateOf(f.date).toLocaleDateString(locale, { weekday: 'short' })}</small>
                        <strong>{dateOf(f.date).getDate()}</strong>
                      </span>
                      <span className="portal-appt-text">
                        <strong>{f.time} · {f.reason}</strong>
                        <small>{t.statusText[status] || (f.source === 'PATIENT_BOOKING' ? t.yourRequest : t.plannedByClinic)}</small>
                      </span>
                      <span className={`badge badge-${statusBadge[status] || 'muted'}`}>
                        {waiting && <ClockIcon size={12} />} {t.status[status] || status}
                      </span>
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
          )}

          {canRead && <MyVisitReports key={patientId} patientId={patientId} lang={lang} locale={locale} onBookFollowUp={() => open('book')} />}

          {/* The status of each report and the doctor's answer appear here */}
          {canRead && <MyEmergencyReports patientId={patientId} text={t.reports} typeLabels={t.form.types} />}
        </div>
      </div>
    </div>
  );
}

export default PatientPortal;
