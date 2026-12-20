import { passwordSmsLink } from '../../utils/passwordSms';

/**
 * "Send by SMS" next to a temporary password (owner: Hagar). Opens the device's SMS app with the guest's number and the
 * message in the guest's language. When the server already sent it (Twilio set up), it says so instead.
 */
export default function SmsButton({ phone, language, login, password, smsSent = false }) {
  if (!password) return null;
  if (smsSent) return <span className="sms-sent">✓ SMS sent to {phone || 'the guest'}</span>;
  if (!phone) return <span className="sms-none">No phone number saved – give the password in person.</span>;
  return (
    <a className="btn btn-outline btn-sm sms-button" href={passwordSmsLink(phone, language, login, password)}>
      Send by SMS to {phone}
    </a>
  );
}
