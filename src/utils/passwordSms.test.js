import { render, screen } from '@testing-library/react';
import SmsButton from '../components/SmsButton/SmsButton';
import { passwordSmsLink, passwordSmsText } from './passwordSms';

describe('the temporary password by SMS', () => {
  test('the text is in the guest language and the link has the bare number', () => {
    expect(passwordSmsText('de', 'SR-214', 'ab12')).toContain('vorläufiges Passwort ist ab12');
    expect(passwordSmsText('xx', 'SR-214', 'ab12')).toContain('room SR-214');
    const link = passwordSmsLink('+49 151 234 567', 'en', 'SR-214', 'ab12');
    expect(link.startsWith('sms:+49151234567?body=')).toBe(true);
    expect(decodeURIComponent(link.split('body=')[1])).toContain('temporary password is ab12');
  });

  test('the button: a link, "SMS sent" or no phone', () => {
    const { rerender } = render(<SmsButton phone="+20 100 111" language="ar" login="SR-1" password="pw" />);
    expect(screen.getByRole('link', { name: /Send by SMS/ })).toHaveAttribute('href', expect.stringMatching(/^sms:\+20100111\?body=/));
    rerender(<SmsButton phone="+20 100 111" login="SR-1" password="pw" smsSent />);
    expect(screen.getByText(/SMS sent/)).toBeInTheDocument();
    rerender(<SmsButton login="SR-1" password="pw" />);
    expect(screen.getByText(/give the password in person/)).toBeInTheDocument();
  });
});
