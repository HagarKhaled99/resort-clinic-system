import { useState } from 'react';
import { KeyIcon } from '../../components/Icons';
import { forgotPin, setUpPin, verifyPin } from '../../utils/roomGuests';

/**
 * G2 – who is reading? A room login is shared by everybody in the room, so before the portal shows anybody's
 * appointments or reports, that person proves who they are with their OWN PIN (the backend enforces it).
 * First time: the one-time setup code the reception gave this person at check-in, date of birth + passport / ID number,
 * then a new PIN of 4 to 8 digits. Booking or the intake form for another adult needs that adult's PIN; reporting an
 * emergency never does (an emergency must never be blocked). Forgot the PIN: a request to the hotel reception (the
 * Forgot-password workflow); after approval a single-use code arrives by SMS and is used in the first-time form.
 */
export const IDENTITY_TEXT = {
  en: {
    title: (name) => `Enter ${name}'s PIN`, why: 'The room login is shared. To see appointments and reports, each person uses their own PIN.',
    pin: 'Personal PIN', open: 'Show my information', first: 'First time? Set your PIN',
    code: "Code from the reception or SMS", setupTitle: 'Set your personal PIN', dob: 'Date of birth', document: 'Passport / ID number (or phone number)',
    newPin: 'New PIN (4–8 digits)', save: 'Save PIN', back: 'I already have a PIN',
    forgot: "Forgot your PIN? Send a request to the hotel reception – after they check it, you get a single-use code by SMS on your own phone.", forgotLink: "Forgot your PIN?", forgotTitle: "Forgot your PIN", send: "Send request",
    sent: "Request sent. When the reception approves it, you get a code by SMS – enter it under \"First time? Set your PIN\". No phone number of yours at the hotel? Go to the reception with your passport / ID.", noPinNeeded: 'Emergency reports always work without the PIN.',
  },
  ar: {
    title: (name) => `أدخل الرقم السري الخاص بـ ${name}`, why: 'حساب الغرفة مشترك. لرؤية المواعيد والتقارير يستخدم كل شخص رقمه السري.',
    pin: 'الرقم السري الشخصي', open: 'اعرض معلوماتي', first: 'أول مرة؟ عيّن رقمك السري',
    code: "الرمز من الاستقبال أو الرسالة النصية", setupTitle: 'تعيين الرقم السري الشخصي', dob: 'تاريخ الميلاد', document: 'رقم جواز السفر / الهوية (أو رقم الهاتف)',
    newPin: 'رقم سري جديد (4–8 أرقام)', save: 'حفظ الرقم السري', back: 'لدي رقم سري بالفعل',
    forgot: "نسيت رقمك السري؟ أرسل طلباً إلى استقبال الفندق – بعد التحقق تصلك رسالة نصية برمز لمرة واحدة على هاتفك.", forgotLink: "نسيت رقمك السري؟", forgotTitle: "نسيت رقمك السري", send: "إرسال الطلب",
    sent: "تم إرسال الطلب. عند موافقة الاستقبال يصلك رمز برسالة نصية – أدخله في \"أول مرة؟ عيّن رقمك السري\". لا يوجد رقم هاتف لك لدى الفندق؟ توجّه إلى الاستقبال مع جواز سفرك / هويتك.", noPinNeeded: 'الإبلاغ عن الطوارئ يعمل دائماً بدون الرقم السري.',
  },
  de: {
    title: (name) => `PIN von ${name} eingeben`, why: 'Der Zimmer-Login wird geteilt. Termine und Berichte sieht jede Person nur mit ihrer eigenen PIN.',
    pin: 'Persönliche PIN', open: 'Meine Informationen anzeigen', first: 'Zum ersten Mal? PIN festlegen',
    code: "Code von der Rezeption oder per SMS", setupTitle: 'Persönliche PIN festlegen', dob: 'Geburtsdatum', document: 'Reisepass- / Ausweisnummer (oder Telefonnummer)',
    newPin: 'Neue PIN (4–8 Ziffern)', save: 'PIN speichern', back: 'Ich habe schon eine PIN',
    forgot: "PIN vergessen? Senden Sie eine Anfrage an die Hotelrezeption – nach der Prüfung erhalten Sie einen Einmalcode per SMS auf Ihr eigenes Telefon.", forgotLink: "PIN vergessen?", forgotTitle: "PIN vergessen", send: "Anfrage senden",
    sent: "Anfrage gesendet. Nach der Freigabe durch die Rezeption erhalten Sie einen Code per SMS – geben Sie ihn unter \"Zum ersten Mal? PIN festlegen\" ein. Keine eigene Telefonnummer beim Hotel? Gehen Sie mit Ihrem Reisepass / Ausweis zur Rezeption.", noPinNeeded: 'Notfälle melden geht immer ohne PIN.',
  },
  it: {
    title: (name) => `Inserisci il PIN di ${name}`, why: "L'accesso della camera è condiviso. Per vedere appuntamenti e referti ognuno usa il proprio PIN.",
    pin: 'PIN personale', open: 'Mostra le mie informazioni', first: 'Prima volta? Imposta il PIN',
    code: "Codice dalla reception o via SMS", setupTitle: 'Imposta il tuo PIN personale', dob: 'Data di nascita', document: 'Numero di passaporto / documento (o telefono)',
    newPin: 'Nuovo PIN (4–8 cifre)', save: 'Salva PIN', back: 'Ho già un PIN',
    forgot: "PIN dimenticato? Invia una richiesta alla reception – dopo il controllo ricevi un codice monouso via SMS sul tuo telefono.", forgotLink: "PIN dimenticato?", forgotTitle: "PIN dimenticato", send: "Invia richiesta",
    sent: "Richiesta inviata. Quando la reception la approva ricevi un codice via SMS – inseriscilo in \"Prima volta? Imposta il PIN\". Nessun tuo numero di telefono in hotel? Vai alla reception con passaporto / documento.", noPinNeeded: 'Le emergenze funzionano sempre senza PIN.',
  },
  ru: {
    title: (name) => `Введите PIN-код: ${name}`, why: 'Вход в номер общий. Чтобы видеть записи и отчёты, каждый использует свой PIN-код.',
    pin: 'Личный PIN-код', open: 'Показать мои данные', first: 'Впервые? Задайте PIN-код',
    code: "Код от ресепшена или из SMS", setupTitle: 'Задайте личный PIN-код', dob: 'Дата рождения', document: 'Номер паспорта / удостоверения (или телефона)',
    newPin: 'Новый PIN-код (4–8 цифр)', save: 'Сохранить PIN-код', back: 'У меня уже есть PIN-код',
    forgot: "Забыли PIN-код? Отправьте запрос на ресепшен – после проверки вы получите одноразовый код по SMS на свой телефон.", forgotLink: "Забыли PIN-код?", forgotTitle: "Забыли PIN-код", send: "Отправить запрос",
    sent: "Запрос отправлен. После одобрения ресепшеном вы получите код по SMS – введите его в \"Впервые? Задайте PIN-код\". Ваш номер телефона не указан в отеле? Подойдите на ресепшен с паспортом / удостоверением.", noPinNeeded: 'Экстренные сообщения всегда работают без PIN-кода.',
  },
  pl: {
    title: (name) => `Wpisz PIN: ${name}`, why: 'Logowanie do pokoju jest wspólne. Aby zobaczyć wizyty i raporty, każdy używa własnego PIN-u.',
    pin: 'Osobisty PIN', open: 'Pokaż moje informacje', first: 'Pierwszy raz? Ustaw PIN',
    code: "Kod z recepcji lub SMS", setupTitle: 'Ustaw osobisty PIN', dob: 'Data urodzenia', document: 'Numer paszportu / dowodu (lub telefonu)',
    newPin: 'Nowy PIN (4–8 cyfr)', save: 'Zapisz PIN', back: 'Mam już PIN',
    forgot: "Nie pamiętasz PIN-u? Wyślij prośbę do recepcji hotelu – po sprawdzeniu dostaniesz jednorazowy kod SMS-em na swój telefon.", forgotLink: "Nie pamiętasz PIN-u?", forgotTitle: "Nie pamiętam PIN-u", send: "Wyślij prośbę",
    sent: "Prośba wysłana. Po akceptacji recepcji dostaniesz kod SMS-em – wpisz go w \"Pierwszy raz? Ustaw PIN\". Hotel nie ma Twojego numeru telefonu? Przyjdź do recepcji z paszportem / dowodem.", noPinNeeded: 'Zgłoszenia nagłe zawsze działają bez PIN-u.',
  },
};

function IdentityGate({ guest, lang = 'en', onVerified }) {
  const t = IDENTITY_TEXT[lang] || IDENTITY_TEXT.en;
  const [mode, setMode] = useState('pin'); // 'pin' | 'setup' | 'forgot'
  const [sent, setSent] = useState(false);
  const [pin, setPin] = useState('');
  const [dob, setDob] = useState('');
  const [document, setDocument] = useState('');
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
      forgotPin(guest.stayId, { dateOfBirth: dob, document })
        .then(() => { setSent(true); setMode('setup'); })
        .catch((err) => setError(err.message))
        .finally(() => setBusy(false));
      return;
    }
    if (mode === 'pin') run(() => verifyPin(guest.stayId, pin));
    else run(() => setUpPin(guest.stayId, { setupCode: code, dateOfBirth: dob, document, pin }));
  };

  return (
    <section className="portal-list portal-identity" aria-label={t.title(guest.name)}>
      <h3><KeyIcon size={16} /> {mode === 'pin' ? t.title(guest.name) : mode === 'forgot' ? t.forgotTitle : t.setupTitle}</h3>
      <p className="portal-people-hint">{t.why}</p>
      <form onSubmit={submit} className="portal-identity-form">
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
            <label>{t.document}
              <input type="text" value={document} onChange={(e) => setDocument(e.target.value)} autoComplete="off" required />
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
        {mode === 'pin' && (
          <button type="button" className="btn btn-link" onClick={() => { setError(''); setMode('forgot'); }}>{t.forgotLink}</button>
        )}
      </form>
      <small>{t.forgot} {t.noPinNeeded}</small>
    </section>
  );
}

export default IdentityGate;
