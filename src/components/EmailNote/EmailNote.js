/**
 * Next to a temporary password or code (owner: Hagar; replaces the SMS / WhatsApp buttons, Dec 2026): says whether
 * the backend e-mailed it to the guest. Not sent (no e-mail on record, or e-mail not set up) = give it in person.
 */
export default function EmailNote({ email, sent = false }) {
  if (sent) return <span className="email-sent">✓ Sent by e-mail to {email}</span>;
  return <span className="email-none">Not e-mailed{email ? '' : ' (no e-mail on record)'} – give it to the guest in person.</span>;
}
