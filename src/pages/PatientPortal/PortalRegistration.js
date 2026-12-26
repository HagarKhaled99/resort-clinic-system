import { useState } from 'react';
import { UserIcon } from '../../components/Icons';
import { ageFromDob } from '../../utils/age';
import { localISO } from '../../utils/dates';
import { needsIdentity, registerForCare } from '../../utils/roomGuests';
import { NATIONALITIES, bareDialCode, isValidPassport, normalPassport, withNationality } from '../Patients/formOptions';
import { REGISTRATION_TEXT } from './registrationText';

const EMPTY = { dateOfBirth: '', gender: '', nationality: '', phone: '', email: '', passport: '', noPassport: false, noPassportReason: '', departureDate: '', pin: '', pin2: '' };

/**
 * A guest (or employee) registers for care: the clinic asks for its own details, because the hotel only tells it the name and
 * the room. An adult with an e-mail address gets a verification code there and
 * chooses the clinic PIN with it; without e-mail the PIN is chosen here; a child is registered by a verified parent (canRegisterChild).
 */
function PortalRegistration({ guest, lang = 'en', canRegisterChild = false, onRegistered }) {
  const t = REGISTRATION_TEXT[lang] || REGISTRATION_TEXT.en;
  const [form, setForm] = useState(EMPTY);
  const [wrong, setWrong] = useState([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const child = Boolean(form.dateOfBirth) && ageFromDob(form.dateOfBirth) < 18;
  const [mailDown, setMailDown] = useState(false); // the code could not be sent: choose the PIN here instead
  const byEmail = needsIdentity() && !child && Boolean(form.email.trim()) && !mailDown;
  const askPin = needsIdentity() && !child && !byEmail;
  const blockedChild = child && !canRegisterChild;
  const field = (name) => ({ name, value: form[name], 'aria-invalid': wrong.includes(name), onChange: (e) => setForm({ ...form, [name]: e.target.value }) });

  const submit = async (e) => {
    e.preventDefault();
    const phone = bareDialCode(form.phone) ? '' : form.phone.trim();
    const missing = ['dateOfBirth', 'gender', 'nationality', ...(form.noPassport ? ['noPassportReason'] : ['passport'])].filter((k) => !form[k].trim());
    if (form.noPassport && !phone) missing.push('phone');
    if (!form.noPassport && form.passport && !isValidPassport(form.passport)) missing.push('passport');
    setWrong(missing);
    if (missing.length) return setError(t.missing);
    if (phone && !/^\+\d{1,4} \d{6,12}$/.test(phone)) { setWrong(['phone']); return setError(t.phoneBad); }
    if (askPin && (!/^\d{4,8}$/.test(form.pin) || form.pin !== form.pin2)) { setWrong(['pin', 'pin2']); return setError(t.pinBad); }
    setBusy(true);
    setError('');
    try {
      return onRegistered(await registerForCare(guest, {
        dateOfBirth: form.dateOfBirth, gender: form.gender, nationality: form.nationality.trim(), phone, email: form.email.trim(), language: lang,
        passport: form.noPassport ? '' : normalPassport(form.passport), noPassportReason: form.noPassport ? form.noPassportReason.trim() : '',
        departureDate: form.departureDate, pin: askPin ? form.pin : '',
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
        <label>{t.dob} *<input type="date" max={localISO()} {...field('dateOfBirth')} /></label>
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
            {form.noPassport
              ? <label>{t.noPassportReason} *<input maxLength={200} {...field('noPassportReason')} /></label>
              : <label>{t.passport} *<input maxLength={20} autoComplete="off" {...field('passport')} /></label>}
            <label className="portal-check">
              <input type="checkbox" checked={form.noPassport} onChange={(e) => setForm({ ...form, noPassport: e.target.checked })} /> {t.noPassport}
            </label>
            <label>{t.phone}{form.noPassport && ' *'}<input type="tel" dir="ltr" placeholder="+20 1001234567" {...field('phone')} /></label>
            <label>{t.email}<input type="email" dir="ltr" maxLength={120} autoComplete="email" {...field('email')} /></label>
            <label>{t.departure}<input type="date" min={localISO()} {...field('departureDate')} /></label>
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
