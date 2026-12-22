// =============================================================
//  The guest's temporary password by SMS (owner: Hagar; feedback Dec 2026). Free: the "Send by SMS" button opens the
//  desk phone's / computer's own SMS app with the text ready (sms: link). The backend can also send it automatically
//  with Twilio when TWILIO_* keys are set – then the result says smsSent: true. Same texts as SmsSender.java.
// =============================================================
const TEXT = {
  en: (room, pw, url) => `GuestCare clinic app – room ${room}: your temporary password is ${pw}. Sign in at ${url} and choose your own password.`,
  ar: (room, pw, url) => `تطبيق عيادة GuestCare – الغرفة ${room}: كلمة المرور المؤقتة هي ${pw}. سجّل الدخول على ${url} واختر كلمة مرور خاصة بك.`,
  de: (room, pw, url) => `GuestCare Klinik-App – Zimmer ${room}: Ihr vorläufiges Passwort ist ${pw}. Melden Sie sich unter ${url} an und wählen Sie ein eigenes Passwort.`,
  it: (room, pw, url) => `App della clinica GuestCare – camera ${room}: la password temporanea è ${pw}. Accedi su ${url} e scegli una tua password.`,
  ru: (room, pw, url) => `Приложение клиники GuestCare – номер ${room}: ваш временный пароль ${pw}. Войдите на ${url} и выберите свой пароль.`,
  pl: (room, pw, url) => `Aplikacja kliniki GuestCare – pokój ${room}: Twoje tymczasowe hasło to ${pw}. Zaloguj się na ${url} i wybierz własne hasło.`,
};

const appUrl = () => (typeof window !== 'undefined' && window.location?.origin) || 'https://guestcare-resort-clinic.vercel.app';

export const passwordSmsText = (language, login, password) => (TEXT[language] || TEXT.en)(login, password, appUrl());

/** sms: link with the number and the text (Android and iPhone both understand "?body="). */
export const passwordSmsLink = (phone, language, login, password) =>
  `sms:${String(phone || '').replace(/[^\d+]/g, '')}?body=${encodeURIComponent(passwordSmsText(language, login, password))}`;

/**
 * WhatsApp link (free, phone app or WhatsApp Web): opens the chat with the text ready, the desk still presses send.
 * wa.me wants the full international number, digits only. '' = no usable number (no country code).
 * An Egyptian mobile typed as "+20 0100…" loses the extra 0.
 */
export const whatsAppLink = (phone, text) => {
  const number = String(phone || '').trim();
  if (!number.startsWith('+')) return '';
  const digits = number.replace(/\D/g, '').replace(/^200(?=1\d{9}$)/, '20');
  return digits.length < 7 ? '' : `https://wa.me/${digits}?text=${encodeURIComponent(text)}`;
};
