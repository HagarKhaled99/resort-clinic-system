import { useState } from 'react';
import { confirmResetCode, requestResetCode } from '../../utils/auth';
import { CloseIcon, KeyIcon } from '../../components/Icons';

/**
 * "Forgot password?" for room guests (owner: Hagar, Dec 2026) – no visit to the reception:
 * 1. room + date of birth + passport / ID  →  a 6-digit code goes to the e-mail the hotel saved at check-in
 * 2. code + new password                   →  signed in with the new password
 * No e-mail at the hotel: the reception gives a new password in person (no request, no approval).
 */
const TEXT = {
  en: { title: 'Forgot your password?', intro: 'Enter your room and your own details as the hotel saved them. We send a 6-digit code to the e-mail you gave the hotel.',
    room: 'Room number', dob: 'Date of birth', document: 'Passport / ID number', send: 'Send code',
    codeIntro: 'Enter the 6-digit code from the e-mail and choose a new password.', code: 'Code from the e-mail',
    password: 'New password (at least 4 characters)', save: 'Save new password', again: 'Send a new code',
    noEmail: 'No e-mail at the hotel? Go to the reception with your passport / ID – they give you a new password at once.', back: 'Back to sign in', close: 'Close', missing: 'Please fill in every field.' },
  ar: { title: 'نسيت كلمة المرور؟', intro: 'أدخل رقم الغرفة وبياناتك كما سجلها الفندق. سنرسل رمزاً من 6 أرقام إلى البريد الإلكتروني الذي أعطيته للفندق.',
    room: 'رقم الغرفة', dob: 'تاريخ الميلاد', document: 'رقم جواز السفر / الهوية', send: 'إرسال الرمز',
    codeIntro: 'أدخل الرمز المكوّن من 6 أرقام من البريد واختر كلمة مرور جديدة.', code: 'الرمز من البريد الإلكتروني',
    password: 'كلمة مرور جديدة (4 أحرف على الأقل)', save: 'حفظ كلمة المرور', again: 'إرسال رمز جديد',
    noEmail: 'لا يوجد بريد إلكتروني لدى الفندق؟ توجّه إلى الاستقبال مع جواز سفرك / هويتك – يعطونك كلمة مرور جديدة فوراً.', back: 'العودة لتسجيل الدخول', close: 'إغلاق', missing: 'يرجى ملء جميع الحقول.' },
  de: { title: 'Passwort vergessen?', intro: 'Geben Sie Ihr Zimmer und Ihre Daten wie im Hotel gespeichert ein. Wir senden einen 6-stelligen Code an die E-Mail, die Sie dem Hotel gegeben haben.',
    room: 'Zimmernummer', dob: 'Geburtsdatum', document: 'Reisepass- / Ausweisnummer', send: 'Code senden',
    codeIntro: 'Geben Sie den 6-stelligen Code aus der E-Mail ein und wählen Sie ein neues Passwort.', code: 'Code aus der E-Mail',
    password: 'Neues Passwort (mindestens 4 Zeichen)', save: 'Neues Passwort speichern', again: 'Neuen Code senden',
    noEmail: 'Keine E-Mail im Hotel? Gehen Sie mit Pass / Ausweis zur Rezeption – Sie erhalten sofort ein neues Passwort.', back: 'Zurück zur Anmeldung', close: 'Schließen', missing: 'Bitte alle Felder ausfüllen.' },
  it: { title: 'Password dimenticata?', intro: 'Inserisci la camera e i tuoi dati come li ha registrati l\'hotel. Inviamo un codice di 6 cifre all\'e-mail data all\'hotel.',
    room: 'Numero di camera', dob: 'Data di nascita', document: 'Numero di passaporto / documento', send: 'Invia codice',
    codeIntro: 'Inserisci il codice di 6 cifre dell\'e-mail e scegli una nuova password.', code: 'Codice dell\'e-mail',
    password: 'Nuova password (almeno 4 caratteri)', save: 'Salva la nuova password', again: 'Invia un nuovo codice',
    noEmail: 'Nessuna e-mail in hotel? Vai alla reception con passaporto / documento – ti danno subito una nuova password.', back: 'Torna all\'accesso', close: 'Chiudi', missing: 'Compila tutti i campi.' },
  ru: { title: 'Забыли пароль?', intro: 'Введите номер комнаты и свои данные, как их записал отель. Мы отправим 6-значный код на e-mail, который вы дали отелю.',
    room: 'Номер комнаты', dob: 'Дата рождения', document: 'Номер паспорта / документа', send: 'Отправить код',
    codeIntro: 'Введите 6-значный код из письма и выберите новый пароль.', code: 'Код из письма',
    password: 'Новый пароль (не менее 4 символов)', save: 'Сохранить пароль', again: 'Отправить новый код',
    noEmail: 'Нет e-mail в отеле? Подойдите на ресепшен с паспортом / документом – вам сразу дадут новый пароль.', back: 'Назад ко входу', close: 'Закрыть', missing: 'Заполните все поля.' },
  pl: { title: 'Nie pamiętasz hasła?', intro: 'Podaj pokój i swoje dane tak, jak zapisał je hotel. Wyślemy 6-cyfrowy kod na e-mail podany w hotelu.',
    room: 'Numer pokoju', dob: 'Data urodzenia', document: 'Numer paszportu / dowodu', send: 'Wyślij kod',
    codeIntro: 'Wpisz 6-cyfrowy kod z e-maila i wybierz nowe hasło.', code: 'Kod z e-maila',
    password: 'Nowe hasło (co najmniej 4 znaki)', save: 'Zapisz nowe hasło', again: 'Wyślij nowy kod',
    noEmail: 'Brak e-maila w hotelu? Idź do recepcji z paszportem / dowodem – od razu dostaniesz nowe hasło.', back: 'Powrót do logowania', close: 'Zamknij', missing: 'Wypełnij wszystkie pola.' },
};

export default function EmailReset({ lang = 'en', onClose }) {
  const t = TEXT[lang] || TEXT.en;
  const [step, setStep] = useState('details'); // 'details' | 'code' | 'done'
  const [roomId, setRoomId] = useState('');
  const [dateOfBirth, setDateOfBirth] = useState('');
  const [document, setDocument] = useState('');
  const [code, setCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [info, setInfo] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const run = async (call, onOk) => {
    setError('');
    setBusy(true);
    const result = await call();
    setBusy(false);
    if (result.ok) onOk(result);
    else setError(result.message);
  };

  const sendCode = (e) => {
    e.preventDefault();
    if (!roomId.trim() || !dateOfBirth || !document.trim()) { setError(t.missing); return; }
    run(() => requestResetCode({ roomId, dateOfBirth, document }), (r) => { setInfo(r.message); setStep('code'); });
  };

  const save = (e) => {
    e.preventDefault();
    if (!code.trim() || newPassword.length < 4) { setError(t.missing); return; }
    run(() => confirmResetCode({ roomId, code, newPassword }), (r) => { setInfo(r.message); setStep('done'); });
  };

  return (
    <div className="login-modal-backdrop" role="dialog" aria-modal="true" aria-label={t.title}>
      <div className="login-modal login-modal-sm" dir={lang === 'ar' ? 'rtl' : 'ltr'}>
        <div className="login-modal-head">
          <h2 className="is-plain"><KeyIcon size={20} /> {t.title}</h2>
          <button type="button" className="icon-btn" onClick={onClose} aria-label={t.close}><CloseIcon /></button>
        </div>
        {step === 'details' && (
          <form onSubmit={sendCode} noValidate>
            <p className="login-modal-note">{t.intro}</p>
            <label className="field"><span>{t.room}</span>
              <input value={roomId} onChange={(e) => setRoomId(e.target.value)} placeholder="SR-214" aria-label={t.room} autoFocus /></label>
            <label className="field"><span>{t.dob}</span>
              <input type="date" value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} aria-label={t.dob} /></label>
            <label className="field"><span>{t.document}</span>
              <input value={document} onChange={(e) => setDocument(e.target.value)} aria-label={t.document} autoComplete="off" /></label>
            {error && <div className="login-error" role="alert">{error}</div>}
            <button className="btn btn-primary login-submit" type="submit" disabled={busy}>{t.send}</button>
            <p className="login-modal-note">{t.noEmail}</p>
          </form>
        )}
        {step === 'code' && (
          <form onSubmit={save} noValidate>
            <p className="login-reset-sent" role="status">{info}</p>
            <p className="login-modal-note">{t.codeIntro}</p>
            <label className="field"><span>{t.code}</span>
              <input value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))} inputMode="numeric"
                     autoComplete="one-time-code" aria-label={t.code} autoFocus /></label>
            <label className="field"><span>{t.password}</span>
              <input type="password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)}
                     autoComplete="new-password" aria-label={t.password} /></label>
            {error && <div className="login-error" role="alert">{error}</div>}
            <button className="btn btn-primary login-submit" type="submit" disabled={busy}>{t.save}</button>
            <button type="button" className="btn btn-link" onClick={() => { setCode(''); setError(''); setStep('details'); }}>{t.again}</button>
          </form>
        )}
        {step === 'done' && (
          <>
            <p className="login-reset-sent" role="status">{info}</p>
            <button type="button" className="btn btn-primary login-submit" onClick={onClose}>{t.back}</button>
          </>
        )}
      </div>
    </div>
  );
}
