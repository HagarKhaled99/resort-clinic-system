import { useState } from 'react';
import { UserIcon } from '../../components/Icons';
import { ageFromDob } from '../../utils/age';
import { localISO } from '../../utils/dates';
import { birthDateProblem, earliestBirthDate, emailMessage, stayMessage } from '../../utils/plausible';
import { needsIdentity, registerForCare } from '../../utils/roomGuests';
import { NATIONALITIES, bareDialCode, isValidPassport, normalPassport, withNationality } from '../Patients/formOptions';
import { intakeTranslations } from '../../data/intakeTranslations';
import { REGISTRATION_TEXT } from './registrationText';

const EMPTY = {
  dateOfBirth: '', gender: '', nationality: '', phone: '', address: '', arrivalDate: '', departureDate: '', travelCompany: '', guidePhone: '',
  email: '', passport: '', noPassport: false, noPassportReason: '', pin: '', pin2: '',
};
const PHONE = /^\+\d{1,4} \d{6,12}$/;

/**
 * A guest (or employee) registers for care: the clinic asks for its own details, because the hotel only tells it the name and
 * the room. An adult with an e-mail address gets a verification code there and
 * chooses the clinic PIN with it; without e-mail the PIN is chosen here; a child is registered by a verified parent (canRegisterChild).
 * The personal part of the paper intake form is asked here, so that the form is complete: a hotel guest must give phone, home
 * address, arrival and departure (a child may leave them out); not everybody has a travel company or a tour guide.
 */
function PortalRegistration({ guest, lang = 'en', canRegisterChild = false, onRegistered }) {
  const t = REGISTRATION_TEXT[lang] || REGISTRATION_TEXT.en;
  const f = (intakeTranslations[lang] || intakeTranslations.en).fields; // same words as on the intake form
  const hotelGuest = Boolean(guest.hotel); // not a resort employee
  const [form, setForm] = useState(EMPTY);
  const [wrong, setWrong] = useState([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const child = Boolean(form.dateOfBirth) && ageFromDob(form.dateOfBirth) < 18;
  const [mailDown, setMailDown] = useState(false); // the code could not be sent: choose the PIN here instead
  const byEmail = needsIdentity() && !child && Boolean(form.email.trim()) && !mailDown;
  const askPin = needsIdentity() && !child && !byEmail;
  const blockedChild = child && !canRegisterChild;
  const must = hotelGuest && !child ? ['phone', 'address', 'arrivalDate', 'departureDate'] : [];
  const star = (name) => (must.includes(name) || (name === 'phone' && form.noPassport) ? ' *' : ` (${t.optional})`);
  const field = (name) => ({ name, value: form[name], 'aria-invalid': wrong.includes(name), onChange: (e) => setForm({ ...form, [name]: e.target.value }) });

  const submit = async (e) => {
    e.preventDefault();
    const phone = bareDialCode(form.phone) ? '' : form.phone.trim();
    const given = { ...form, phone };
    const missing = ['dateOfBirth', 'gender', 'nationality', ...must, ...(form.noPassport ? ['noPassportReason'] : ['passport'])].filter((k) => !given[k].trim());
    if (form.noPassport && !phone && !missing.includes('phone')) missing.push('phone');
    if (!form.noPassport && form.passport && !isValidPassport(form.passport)) missing.push('passport');
    setWrong(missing);
    if (missing.length) return setError(t.missing);
    if (birthDateProblem(form.dateOfBirth)) { setWrong(['dateOfBirth']); return setError(t.dobBad); }
    if (emailMessage(form.email)) { setWrong(['email']); return setError(t.emailBad); }
    const badPhone = [['phone', phone], ['guidePhone', form.guidePhone.trim()]].find(([, value]) => value && !PHONE.test(value));
    if (badPhone) { setWrong([badPhone[0]]); return setError(t.phoneBad); }
    if (form.arrivalDate && form.departureDate && form.departureDate < form.arrivalDate) { setWrong(['departureDate']); return setError(t.datesBad); }
    if (stayMessage(form.arrivalDate, form.departureDate, form.dateOfBirth)) { setWrong(['arrivalDate', 'departureDate']); return setError(t.stayBad); }
    if (askPin && (!/^\d{4,8}$/.test(form.pin) || form.pin !== form.pin2)) { setWrong(['pin', 'pin2']); return setError(t.pinBad); }
    setBusy(true);
    setError('');
    try {
      return onRegistered(await registerForCare(guest, {
        dateOfBirth: form.dateOfBirth, gender: form.gender, nationality: form.nationality.trim(), phone, email: form.email.trim(), language: lang,
        passport: form.noPassport ? '' : normalPassport(form.passport), noPassportReason: form.noPassport ? form.noPassportReason.trim() : '',
        address: form.address.trim(), arrivalDate: form.arrivalDate, departureDate: form.departureDate,
        travelCompany: form.travelCompany.trim(), guidePhone: form.guidePhone.trim(), pin: askPin ? form.pin : '',
      }), form.dateOfBirth);
    } catch (problem) {
      setBusy(false);
      if (problem.status === 503 && byEmail) { setMailDown(true); return setError(t.mailDown); }
      return setError(problem.message);
    }
  };

  const pinField = (name) => (
    <label>{t[name]}
      <input type="password" inputMode="numeric" autoComplete="new-password" {...field(name)}
             onChange={(e) => setForm({ ...form, [name]: e.target.value.replace(/\D/g, '').slice(0, 8) })} />
    </label>
  );

  return (
    <section className="portal-list portal-identity" aria-label={t.title(guest.name)}>
      <h3><UserIcon size={16} /> {t.title(guest.name)}</h3>
      <p className="portal-people-hint">{t.why}</p>
      <form onSubmit={submit} className="portal-identity-form" noValidate>
        <label>{t.dob} *<input type="date" min={earliestBirthDate()} max={localISO()} {...field('dateOfBirth')} /></label>
        {blockedChild ? <p className="portal-notice is-error" role="alert">{t.child}</p> : (
          <>
            <label>{t.sex} *
              <select {...field('gender')}>
                <option value="">{t.choose}</option>
                <option value="Female">{t.female}</option>
                <option value="Male">{t.male}</option>
              </select>
            </label>
            <label>{t.nationality} *
              <input list="portal-nationalities" autoComplete="off" {...field('nationality')}
                     onChange={(e) => setForm(withNationality(form, e.target.value))} />
            </label>
            <datalist id="portal-nationalities">{NATIONALITIES.map((n) => <option key={n} value={n} />)}</datalist>
            {hotelGuest && <label>{f.roomNumber}<input value={guest.room} readOnly dir="ltr" /></label>}
            <label>{t.phone}{star('phone')}<input type="tel" dir="ltr" placeholder="+20 1001234567" {...field('phone')} /></label>
            <label>{f.homeAddress}{star('address')}<input maxLength={200} autoComplete="street-address" {...field('address')} /></label>
            {hotelGuest && (
              <>
                <label>{f.arrivalDate}{star('arrivalDate')}<input type="date" max={localISO()} {...field('arrivalDate')} /></label>
                <label>{f.departureDate}{star('departureDate')}<input type="date" min={localISO()} {...field('departureDate')} /></label>
                <label>{f.travelCompany}{star('travelCompany')}<input maxLength={100} {...field('travelCompany')} /></label>
                <label>{f.tourGuideTelephone}{star('guidePhone')}<input type="tel" dir="ltr" placeholder="+20 1001234567" {...field('guidePhone')} /></label>
              </>
            )}
            {form.noPassport
              ? <label>{t.noPassportReason} *<input maxLength={200} {...field('noPassportReason')} /></label>
              : <label>{t.passport} *<input maxLength={20} autoComplete="off" {...field('passport')} /></label>}
            <label className="portal-check">
              <input type="checkbox" checked={form.noPassport} onChange={(e) => setForm({ ...form, noPassport: e.target.checked })} /> {t.noPassport}
            </label>
            <label>{t.email}<input type="email" dir="ltr" maxLength={120} autoComplete="email" {...field('email')} /></label>
            {byEmail && <small>{t.byEmail}</small>}
            {askPin && <>{pinField('pin')}{pinField('pin2')}<small>{t.pinWhy}</small></>}
            {error && <p className="portal-notice is-error" role="alert">{error}</p>}
            <button type="submit" className="btn btn-primary" disabled={busy}>{busy ? t.saving : t.save}</button>
          </>
        )}
      </form>
      <small>{t.emergency}</small>
    </section>
  );
}

export default PortalRegistration;
