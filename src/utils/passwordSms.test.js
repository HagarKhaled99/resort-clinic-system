import { render, screen } from '@testing-library/react';
import SmsButton from '../components/SmsButton/SmsButton';
import { passwordSmsLink, passwordSmsText, whatsAppLink } from './passwordSms';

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

describe('the free WhatsApp button', () => {
  test('the link has the international number (digits only) and the whole message', () => {
    const link = new URL(whatsAppLink('+49 151 234 567', 'password ab&12 – ok?'));
    expect(link.origin + link.pathname).toBe('https://wa.me/49151234567');
    expect(link.searchParams.get('text')).toBe('password ab&12 – ok?');
  });

  test('an Egyptian number typed with its extra 0 still works', () => {
    expect(whatsAppLink('+20 01001234567', 'x')).toBe('https://wa.me/201001234567?text=x');
    expect(whatsAppLink('+20 1001234567', 'x')).toBe('https://wa.me/201001234567?text=x');
  });

  test('no link without a country code or a number', () => {
    expect(whatsAppLink('01001234567', 'x')).toBe('');
    expect(whatsAppLink('+966 ', 'x')).toBe('');
    expect(whatsAppLink(null, 'x')).toBe('');
  });

  test('the button has the guest language text and is hidden once the SMS was sent', () => {
    const { rerender } = render(<SmsButton phone="+20 1001234567" language="ar" login="SR-1" password="pw" />);
    const button = screen.getByRole('link', { name: 'Send on WhatsApp' });
    expect(new URL(button.href).searchParams.get('text')).toBe(passwordSmsText('ar', 'SR-1', 'pw'));
    expect(button).toHaveAttribute('rel', 'noopener noreferrer');
    rerender(<SmsButton phone="+20 1001234567" login="SR-1" password="pw" smsSent />);
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });
});
