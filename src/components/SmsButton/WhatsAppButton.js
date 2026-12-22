import { whatsAppLink } from '../../utils/passwordSms';

/** "Send on WhatsApp": opens WhatsApp in a new tab with the guest's number and the message ready to send. */
export default function WhatsAppButton({ phone, text }) {
  const link = whatsAppLink(phone, text);
  if (!link) return null;
  return (
    <a className="btn btn-outline btn-sm sms-button" href={link} target="_blank" rel="noopener noreferrer">
      Send on WhatsApp
    </a>
  );
}
