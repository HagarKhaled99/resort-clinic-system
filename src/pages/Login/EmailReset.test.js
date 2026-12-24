import { fireEvent, render, screen } from '@testing-library/react';
import EmailReset from './EmailReset';
import * as auth from '../../utils/auth';

jest.mock('../../utils/auth', () => ({ requestResetCode: jest.fn(), confirmResetCode: jest.fn() }));

const type = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

test('room guest: details, then the e-mailed code and a new password', async () => {
  auth.requestResetCode.mockResolvedValue({ ok: true, message: 'A 6-digit code was sent.' });
  auth.confirmResetCode.mockResolvedValue({ ok: true, message: 'Your password was changed. You can sign in now.' });
  render(<EmailReset onClose={jest.fn()} onNoEmail={jest.fn()} />);
  type('Room number', 'SR-214');
  type('Date of birth', '1992-03-14');
  type('Passport / ID number', 'C01X00T47');
  fireEvent.click(screen.getByRole('button', { name: 'Send code' }));
  expect(await screen.findByText('A 6-digit code was sent.')).toBeInTheDocument();
  expect(auth.requestResetCode).toHaveBeenCalledWith({ roomId: 'SR-214', dateOfBirth: '1992-03-14', document: 'C01X00T47' });

  type('Code from the e-mail', '12a3456');
  type('New password (at least 4 characters)', 'sunny42');
  fireEvent.click(screen.getByRole('button', { name: 'Save new password' }));
  expect(await screen.findByText(/password was changed/)).toBeInTheDocument();
  expect(auth.confirmResetCode).toHaveBeenCalledWith({ roomId: 'SR-214', code: '123456', newPassword: 'sunny42' });
});

test('missing details are not sent; no e-mail goes to the reception form', () => {
  const onNoEmail = jest.fn();
  render(<EmailReset onClose={jest.fn()} onNoEmail={onNoEmail} />);
  fireEvent.click(screen.getByRole('button', { name: 'Send code' }));
  expect(screen.getByRole('alert')).toHaveTextContent('Please fill in every field.');
  expect(auth.requestResetCode).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole('button', { name: /No e-mail at the hotel/ }));
  expect(onNoEmail).toHaveBeenCalled();
});

test('a wrong code shows the server message', async () => {
  auth.requestResetCode.mockResolvedValue({ ok: true, message: 'sent' });
  auth.confirmResetCode.mockResolvedValue({ ok: false, message: 'The code is wrong or has expired. Ask for a new code.' });
  render(<EmailReset onClose={jest.fn()} onNoEmail={jest.fn()} />);
  type('Room number', 'SR-214');
  type('Date of birth', '1992-03-14');
  type('Passport / ID number', 'C01X00T47');
  fireEvent.click(screen.getByRole('button', { name: 'Send code' }));
  await screen.findByText('sent');
  type('Code from the e-mail', '000000');
  type('New password (at least 4 characters)', 'sunny42');
  fireEvent.click(screen.getByRole('button', { name: 'Save new password' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('wrong or has expired');
});
