import { useState } from 'react';
import { KeyIcon } from '../../components/Icons';
import { forgotPin, setUpPin, verifyPin } from '../../utils/roomGuests';

/**
 * Who is reading? A room login is shared by everybody in the room and opened by the hotel, so before the portal shows anybody's
 * information, that person enters their OWN clinic PIN (the backend enforces it). The PIN is chosen when registering for care.
 * Forgot it, or registered at the clinic desk without one: a one-time code from the CLINIC – by e-mail to the address the
 * clinic has; without e-mail the request goes to the nurse, who gives the code in person. The hotel cannot give or reset it. Emergencies never need a PIN.
 */
export const IDENTITY_TEXT = {
  en: {
    title: (name) => `Enter ${name}'s PIN`, why: 'The room login is shared. To see appointments and reports, each person uses their own PIN.', whyAlone: "To protect your medical information, enter your PIN once. You are not asked again until you sign out.",
    pin: 'Personal PIN', open: 'Show my information', first: "Have a verification code? Set a new PIN", ask: "Send a verification code to my e-mail", fresh: "We sent a verification code to your e-mail. Enter it here and choose your PIN. Look in the spam folder too.",
    code: "Verification code", setupTitle: 'Set your personal PIN', dob: 'Date of birth',
    newPin: 'New PIN (4–8 digits)', save: 'Save PIN', back: 'I already have a PIN',
    forgot: "Forgot your PIN? Enter your date of birth – a one-time code goes to the e-mail address you gave the clinic.", forgotLink: "Forgot your PIN?", forgotTitle: "Forgot your PIN", send: "Send code",
    sent: "If the date of birth is right, a one-time code is on its way to your e-mail. No e-mail? The nurse at the clinic has your request and gives you a code when you show your passport / ID.", noPinNeeded: 'Emergency reports always work without the PIN.',
  },
  ar: {
    title: (name) => `أدخل الرقم السري الخاص بـ ${name}`, why: 'حساب الغرفة مشترك. لرؤية المواعيد والتقارير يستخدم كل شخص رقمه السري.', whyAlone: "لحماية معلوماتك الطبية أدخل رقمك السري مرة واحدة فقط. لن نطلبه مرة أخرى حتى تسجّل الخروج.",
    pin: 'الرقم السري الشخصي', open: 'اعرض معلوماتي', first: "لديك رمز تحقق؟ عيّن رقمًا سريًا جديدًا", ask: "أرسل رمز التحقق إلى بريدي", fresh: "أرسلنا رمز تحقق إلى بريدك. أدخله هنا واختر رقمك السري. راجع مجلد الرسائل غير المرغوبة أيضًا.",
    code: "رمز التحقق", setupTitle: 'تعيين الرقم السري الشخصي', dob: 'تاريخ الميلاد',
    newPin: 'رقم سري جديد (4–8 أرقام)', save: 'حفظ الرقم السري', back: 'لدي رقم سري بالفعل',
    forgot: "نسيت رقمك السري؟ أدخل تاريخ ميلادك – يُرسل رمز لمرة واحدة إلى البريد الإلكتروني الذي أعطيته للعيادة.", forgotLink: "نسيت رقمك السري؟", forgotTitle: "نسيت رقمك السري", send: "إرسال الرمز",
    sent: "إذا كان تاريخ الميلاد صحيحًا، فالرمز في الطريق إلى بريدك الإلكتروني. لا يوجد بريد؟ وصل طلبك إلى الممرضة في العيادة، وستعطيك رمزًا عند إظهار جواز السفر / الهوية.", noPinNeeded: 'الإبلاغ عن الطوارئ يعمل دائماً بدون الرقم السري.',
  },
  de: {
    title: (name) => `PIN von ${name} eingeben`, why: 'Der Zimmer-Login wird geteilt. Termine und Berichte sieht jede Person nur mit ihrer eigenen PIN.', whyAlone: "Zum Schutz Ihrer medizinischen Daten geben Sie Ihre PIN einmal ein. Bis zur Abmeldung werden Sie nicht erneut gefragt.",
    pin: 'Persönliche PIN', open: 'Meine Informationen anzeigen', first: "Haben Sie einen Bestätigungscode? Neue PIN festlegen", ask: "Bestätigungscode an meine E-Mail senden", fresh: "Wir haben einen Bestätigungscode an Ihre E-Mail gesendet. Geben Sie ihn hier ein und wählen Sie Ihre PIN. Sehen Sie auch im Spam-Ordner nach.",
    code: "Bestätigungscode", setupTitle: 'Persönliche PIN festlegen', dob: 'Geburtsdatum',
    newPin: 'Neue PIN (4–8 Ziffern)', save: 'PIN speichern', back: 'Ich habe schon eine PIN',
    forgot: "PIN vergessen? Geben Sie Ihr Geburtsdatum ein – ein Einmalcode geht an die E-Mail-Adresse, die Sie der Klinik gegeben haben.", forgotLink: "PIN vergessen?", forgotTitle: "PIN vergessen", send: "Code senden",
    sent: "Wenn das Geburtsdatum stimmt, ist ein Einmalcode an Ihre E-Mail unterwegs. Keine E-Mail? Die Pflegekraft der Klinik hat Ihre Anfrage und gibt Ihnen einen Code, wenn Sie Pass / Ausweis zeigen.", noPinNeeded: 'Notfälle melden geht immer ohne PIN.',
  },
  it: {
    title: (name) => `Inserisci il PIN di ${name}`, why: "L'accesso della camera è condiviso. Per vedere appuntamenti e referti ognuno usa il proprio PIN.", whyAlone: "Per proteggere le sue informazioni mediche inserisca il PIN una sola volta. Non verrà richiesto di nuovo fino all'uscita.",
    pin: 'PIN personale', open: 'Mostra le mie informazioni', first: "Ha un codice di verifica? Imposti un nuovo PIN", ask: "Invia un codice di verifica alla mia e-mail", fresh: "Abbiamo inviato un codice di verifica alla sua e-mail. Lo inserisca qui e scelga il PIN. Controlli anche lo spam.",
    code: "Codice di verifica", setupTitle: 'Imposta il tuo PIN personale', dob: 'Data di nascita',
    newPin: 'Nuovo PIN (4–8 cifre)', save: 'Salva PIN', back: 'Ho già un PIN',
    forgot: "PIN dimenticato? Inserisca la data di nascita – un codice monouso arriva all'indirizzo e-mail dato alla clinica.", forgotLink: "PIN dimenticato?", forgotTitle: "PIN dimenticato", send: "Invia codice",
    sent: "Se la data di nascita è giusta, un codice monouso è in arrivo alla sua e-mail. Nessuna e-mail? L'infermiera della clinica ha la sua richiesta e le dà un codice mostrando passaporto / documento.", noPinNeeded: 'Le emergenze funzionano sempre senza PIN.',
  },
  ru: {
    title: (name) => `Введите PIN-код: ${name}`, why: 'Вход в номер общий. Чтобы видеть записи и отчёты, каждый использует свой PIN-код.', whyAlone: "Чтобы защитить ваши медицинские данные, введите PIN-код один раз. До выхода из системы он больше не потребуется.",
    pin: 'Личный PIN-код', open: 'Показать мои данные', first: "Есть код подтверждения? Задайте новый PIN-код", ask: "Отправить код подтверждения на мой e-mail", fresh: "Мы отправили код подтверждения на ваш e-mail. Введите его здесь и выберите PIN-код. Проверьте и папку «Спам».",
    code: "Код подтверждения", setupTitle: 'Задайте личный PIN-код', dob: 'Дата рождения',
    newPin: 'Новый PIN-код (4–8 цифр)', save: 'Сохранить PIN-код', back: 'У меня уже есть PIN-код',
    forgot: "Забыли PIN-код? Введите дату рождения – одноразовый код придёт на e-mail, который вы дали клинике.", forgotLink: "Забыли PIN-код?", forgotTitle: "Забыли PIN-код", send: "Отправить код",
    sent: "Если дата рождения верна, одноразовый код уже отправлен на ваш e-mail. Нет e-mail? Медсестра клиники получила ваш запрос и даст код по паспорту / документу.", noPinNeeded: 'Экстренные сообщения всегда работают без PIN-кода.',
  },
  pl: {
    title: (name) => `Wpisz PIN: ${name}`, why: 'Logowanie do pokoju jest wspólne. Aby zobaczyć wizyty i raporty, każdy używa własnego PIN-u.', whyAlone: "Aby chronić Twoje dane medyczne, wpisz PIN jeden raz. Nie zapytamy ponownie aż do wylogowania.",
    pin: 'Osobisty PIN', open: 'Pokaż moje informacje', first: "Masz kod weryfikacyjny? Ustaw nowy PIN", ask: "Wyślij kod weryfikacyjny na mój e-mail", fresh: "Wysłaliśmy kod weryfikacyjny na Twój e-mail. Wpisz go tutaj i wybierz PIN. Sprawdź też folder spam.",
    code: "Kod weryfikacyjny", setupTitle: 'Ustaw osobisty PIN', dob: 'Data urodzenia',
    newPin: 'Nowy PIN (4–8 cyfr)', save: 'Zapisz PIN', back: 'Mam już PIN',
    forgot: "Nie pamiętasz PIN-u? Podaj datę urodzenia – jednorazowy kod przyjdzie na adres e-mail podany w klinice.", forgotLink: "Nie pamiętasz PIN-u?", forgotTitle: "Nie pamiętam PIN-u", send: "Wyślij kod",
    sent: "Jeśli data urodzenia się zgadza, jednorazowy kod jest w drodze na Twój e-mail. Brak e-maila? Pielęgniarka w klinice ma Twoją prośbę i da Ci kod po okazaniu paszportu / dowodu.", noPinNeeded: 'Zgłoszenia nagłe zawsze działają bez PIN-u.',
  },
};

/** codeSent = { dateOfBirth } right after registering: the code is already in their e-mail. */
function IdentityGate({ guest, lang = 'en', onVerified, codeSent = null, alone = false }) {
  const t = IDENTITY_TEXT[lang] || IDENTITY_TEXT.en;
  const [mode, setMode] = useState(codeSent || guest.pinSet === false ? 'setup' : 'pin'); // 'pin' | 'setup' | 'forgot'
  const [sent, setSent] = useState(false);
  const [pin, setPin] = useState('');
  const [dob, setDob] = useState(codeSent?.dateOfBirth || '');
  const [code, setCode] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const run = async (action) => {
    setBusy(true);
    setError('');
    try {
      onVerified(await action());
    } catch (e) {
      if (e.status === 409 && mode === 'pin') setMode('setup'); // no PIN yet
      setError(e.message);
    } finally {
      setBusy(false);
      setPin('');
    }
  };

  const submit = (e) => {
    e.preventDefault();
    if (mode === 'forgot') {
      setBusy(true);
      setError('');
      forgotPin(guest.ref, { dateOfBirth: dob })
        .then(() => { setSent(true); setMode('setup'); })
        .catch((err) => setError(err.message))
        .finally(() => setBusy(false));
      return;
    }
    if (mode === 'pin') run(() => verifyPin(guest.ref, pin));
    else run(() => setUpPin(guest.ref, { code, dateOfBirth: dob, pin }));
  };

  return (
    <section className="portal-list portal-identity" aria-label={t.title(guest.name)}>
      <h3><KeyIcon size={16} /> {mode === 'pin' ? t.title(guest.name) : mode === 'forgot' ? (guest.pinSet === false ? t.setupTitle : t.forgotTitle) : t.setupTitle}</h3>
      <p className="portal-people-hint">{alone ? t.whyAlone : t.why}</p>
      <form onSubmit={submit} className="portal-identity-form">
        {codeSent && !sent && mode === 'setup' && <p className="portal-notice" role="status">{t.fresh}</p>}
        {sent && mode === 'setup' && <p className="portal-notice" role="status">{t.sent}</p>}
        {mode !== 'pin' && (
          <>
            {mode === 'setup' && (
              <label>{t.code}
                <input type="text" value={code} onChange={(e) => setCode(e.target.value)} autoComplete="off" required />
              </label>
            )}
            <label>{t.dob}
              <input type="date" value={dob} onChange={(e) => setDob(e.target.value)} required />
            </label>
          </>
        )}
        {mode !== 'forgot' && (
          <label>{mode === 'pin' ? t.pin : t.newPin}
            <input type="password" inputMode="numeric" pattern="\d{4,8}" value={pin} autoComplete="off"
                   onChange={(e) => setPin(e.target.value.replace(/\D/g, '').slice(0, 8))} required />
          </label>
        )}
        {error && <p className="portal-notice is-error" role="alert">{error}</p>}
        <button type="submit" className="btn btn-primary" disabled={busy}>{mode === 'pin' ? t.open : mode === 'forgot' ? t.send : t.save}</button>
        <button type="button" className="btn btn-link" onClick={() => { setError(''); setMode(mode === 'pin' ? 'setup' : 'pin'); }}>
          {mode === 'pin' ? t.first : t.back}
        </button>
        {mode !== 'forgot' && (
          <button type="button" className="btn btn-link" onClick={() => { setError(''); setMode('forgot'); }}>{mode === 'pin' ? t.forgotLink : t.ask}</button>
        )}
      </form>
      <small>{t.forgot} {t.noPinNeeded}</small>
    </section>
  );
}

export default IdentityGate;
