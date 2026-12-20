import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import GuestAccounts, { guestsWithoutLogin } from './GuestAccounts';
import { login, logout, requestPasswordReset, listRoomAccounts } from '../../utils/auth';
import { getPatients } from '../../utils/patientStore';

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
});

test('lists staying guests without a room login (Anna is checked in to SR-214, staff are not guests)', async () => {
  const waiting = guestsWithoutLogin(getPatients(), await listRoomAccounts());
  const names = waiting.map((p) => p.name);
  expect(names).not.toContain('Anna Müller');
  expect(names).not.toContain('Sara Hassan'); // staff
  expect(names).toContain('Ivan Petrov');
});

test('the nurse checks a new guest in from the page', async () => {
  render(<GuestAccounts />);
  fireEvent.click(await screen.findByRole('button', { name: 'Check in Ivan Petrov' }));
  await screen.findByRole('option', { name: 'CB-108' }); // the free rooms are loaded first
  fireEvent.change(screen.getByLabelText('Room'), { target: { value: 'CB-108' } });
  fireEvent.click(screen.getByRole('button', { name: 'Check in' }));
  // the temporary password stays visible after the check-in
  expect(await screen.findByText(/checked in to CB-108/i)).toHaveTextContent(/temporary password \d{6}/);
  await waitFor(() => expect(screen.getByRole('button', { name: 'Check out room CB-108' })).toBeInTheDocument());
});

test('"Forgot password" requests of guests appear on the page', async () => {
  logout();
  await requestPasswordReset('SR-214');
  await login('nurse', '1234', 'nurse');
  render(<GuestAccounts />);
  expect(await screen.findByRole('button', { name: /reset password/i })).toBeInTheDocument();
});
