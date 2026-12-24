import { useState } from 'react';
import { KeyIcon } from '../../components/Icons';
import { forgotPin, setUpPin, verifyPin } from '../../utils/roomGuests';

/**
 * G2 – who is reading? A room login is shared by everybody in the room, so before the portal shows anybody's
 * appointments or reports, that person proves who they are with their OWN PIN (the backend enforces it).
 * First time: the one-time setup code the reception gave this person at check-in, date of birth + passport / ID number,
 * then a new PIN of 4 to 8 digits. Booking or the intake form for another adult needs that adult's PIN; reporting an
 * emergency never does (an emergency must never be blocked). Forgot the PIN: a single-use code by e-mail at once (no
 * hotel approval) if the guest gave an e-mail at check-in; otherwise the reception gives a new code in person.
 */
export const IDENTITY_TEXT = {
  en: {
    title: (name) => `Enter ${name}'s PIN`, why: 'The room login is shared. To see appointments and reports, each person uses their own PIN.',
    pin: 'Personal PIN', open: 'Show my information', first: 'First time? Set your PIN',
    code: "Code from the reception or e-mail", setupTitle: 'Set your personal PIN', dob: 'Date of birth', document: 'Passport / ID number (or phone number)',
    newPin: 'New PIN (4–8 digits)', save: 'Save PIN', back: 'I already have a PIN',
    forgot: "Forgot your PIN? Enter your date of birth and passport / ID – a single-use code comes at once to the e-mail you gave the hotel.", forgotLink: "Forgot your PIN?", forgotTitle: "Forgot your PIN", send: "Send code",
    sent: "If an e-mail of yours is on record, the code is on its way – enter it under \"First time? Set your PIN\". No e-mail at the hotel? Go to the reception with your passport / ID: they give you a code at once.", noPinNeeded: 'Emergency reports always work without the PIN.',
  },
  ar: {
    title: (name) => `أدخل الرقم السري الخاص بـ ${name}`, why: 'حساب الغرفة مشترك. لرؤية المواعيد والتقارير يستخدم كل شخص رقمه السري.',
    pin: 'الرقم السري الشخصي', open: 'اعرض معلوماتي', first: 'أول مرة؟ عيّن رقمك السري',
    code: "الرمز من الاستقبال أو البريد الإلكتروني", setupTitle: 'تعيين الرقم السري الشخصي', dob: 'تاريخ الميلاد', document: 'رقم جواز السفر / الهوية (أو رقم الهاتف)',
    newPin: 'رقم سري جديد (4–8 أرقام)', save: 'حفظ الرقم السري', back: 'لدي رقم سري بالفعل',
    forgot: "نسيت رقمك السري؟ أدخل تاريخ ميلادك وجواز سفرك / هويتك – يصلك فوراً رمز لمرة واحدة على البريد الإلكتروني الذي أعطيته للفندق.", forgotLink: "نسيت رقمك السري؟", forgotTitle: "نسيت رقمك السري", send: "إرسال الرمز",
    sent: "إذا كان بريدك الإلكتروني مسجلاً فالرمز في الطريق – أدخله في \"أول مرة؟ عيّن رقمك السري\". لا يوجد بريد لدى الفندق؟ توجّه إلى الاستقبال مع جواز سفرك / هويتك ليعطوك رمزاً فوراً.", noPinNeeded: 'الإبلاغ عن الطوارئ يعمل دائماً بدون الرقم السري.',
  },
  de: {
    title: (name) => `PIN von ${name} eingeben`, why: 'Der Zimmer-Login wird geteilt. Termine und Berichte sieht jede Person nur mit ihrer eigenen PIN.',
    pin: 'Persönliche PIN', open: 'Meine Informationen anzeigen', first: 'Zum ersten Mal? PIN festlegen',
    code: "Code von der Rezeption oder per E-Mail", setupTitle: 'Persönliche PIN festlegen', dob: 'Geburtsdatum', document: 'Reisepass- / Ausweisnummer (oder Telefonnummer)',
    newPin: 'Neue PIN (4–8 Ziffern)', save: 'PIN speichern', back: 'Ich habe schon eine PIN',
    forgot: "PIN vergessen? Geben Sie Geburtsdatum und Pass / Ausweis ein – ein Einmalcode kommt sofort an die E-Mail, die Sie dem Hotel gegeben haben.", forgotLink: "PIN vergessen?", forgotTitle: "PIN vergessen", send: "Code senden",
    sent: "Wenn Ihre E-Mail gespeichert ist, ist der Code unterwegs – geben Sie ihn unter \"Zum ersten Mal? PIN festlegen\" ein. Keine E-Mail im Hotel? Gehen Sie mit Pass / Ausweis zur Rezeption: Sie erhalten sofort einen Code.", noPinNeeded: 'Notfälle melden geht immer ohne PIN.',
  },
  it: {
    title: (name) => `Inserisci il PIN di ${name}`, why: "L'accesso della camera è condiviso. Per vedere appuntamenti e referti ognuno usa il proprio PIN.",
    pin: 'PIN personale', open: 'Mostra le mie informazioni', first: 'Prima volta? Imposta il PIN',
    code: "Codice dalla reception o via e-mail", setupTitle: 'Imposta il tuo PIN personale', dob: 'Data di nascita', document: 'Numero di passaporto / documento (o telefono)',
    newPin: 'Nuovo PIN (4–8 cifre)', save: 'Salva PIN', back: 'Ho già un PIN',
    forgot: "PIN dimenticato? Inserisci data di nascita e passaporto / documento – un codice monouso arriva subito all'e-mail data all'hotel.", forgotLink: "PIN dimenticato?", forgotTitle: "PIN dimenticato", send: "Invia codice",
    sent: "Se la tua e-mail è registrata, il codice è in arrivo – inseriscilo in \"Prima volta? Imposta il PIN\". Nessuna e-mail in hotel? Vai alla reception con passaporto / documento: ti danno subito un codice.", noPinNeeded: 'Le emergenze funzionano sempre senza PIN.',
  },
  ru: {
    title: (name) => `Введите PIN-код: ${name}`, why: 'Вход в номер общий. Чтобы видеть записи и отчёты, каждый использует свой PIN-код.',
    pin: 'Личный PIN-код', open: 'Показать мои данные', first: 'Впервые? Задайте PIN-код',
    code: "Код от ресепшена или из e-mail", setupTitle: 'Задайте личный PIN-код', dob: 'Дата рождения', document: 'Номер паспорта / удостоверения (или телефона)',
    newPin: 'Новый PIN-код (4–8 цифр)', save: 'Сохранить PIN-код', back: 'У меня уже есть PIN-код',
    forgot: "Забыли PIN-код? Введите дату рождения и паспорт / документ – одноразовый код сразу придёт на e-mail, который вы дали отелю.", forgotLink: "Забыли PIN-код?", forgotTitle: "Забыли PIN-код", send: "Отправить код",
    sent: "Если ваш e-mail записан, код уже в пути – введите его в \"Впервые? Задайте PIN-код\". Нет e-mail в отеле? Подойдите на ресепшен с паспортом / документом: вам сразу дадут код.", noPinNeeded: 'Экстренные сообщения всегда работают без PIN-кода.',
  },
  pl: {
    title: (name) => `Wpisz PIN: ${name}`, why: 'Logowanie do pokoju jest wspólne. Aby zobaczyć wizyty i raporty, każdy używa własnego PIN-u.',
    pin: 'Osobisty PIN', open: 'Pokaż moje informacje', first: 'Pierwszy raz? Ustaw PIN',
    code: "Kod z recepcji lub z e-maila", setupTitle: 'Ustaw osobisty PIN', dob: 'Data urodzenia', document: 'Numer paszportu / dowodu (lub telefonu)',
    newPin: 'Nowy PIN (4–8 cyfr)', save: 'Zapisz PIN', back: 'Mam już PIN',
    forgot: "Nie pamiętasz PIN-u? Podaj datę urodzenia i paszport / dowód – jednorazowy kod od razu przyjdzie na e-mail podany w hotelu.", forgotLink: "Nie pamiętasz PIN-u?", forgotTitle: "Nie pamiętam PIN-u", send: "Wyślij kod",
    sent: "Jeśli Twój e-mail jest zapisany, kod jest w drodze – wpisz go w \"Pierwszy raz? Ustaw PIN\". Brak e-maila w hotelu? Idź do recepcji z paszportem / dowodem: od razu dostaniesz kod.", noPinNeeded: 'Zgłoszenia nagłe zawsze działają bez PIN-u.',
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
