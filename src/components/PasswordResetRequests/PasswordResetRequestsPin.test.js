import { fireEvent, render, screen } from '@testing-library/react';
import PasswordResetRequests from './PasswordResetRequests';
import * as auth from '../../utils/auth';

jest.mock('../../utils/auth', () => ({
  listPasswordResetRequests: jest.fn(), resetPassword: jest.fn(), rejectResetRequest: jest.fn(),
  RESET_REQUESTS_CHANGED: 'reset-requests-changed',
}));

const pinRequest = { id: 9, username: 'SR-121', name: 'Nora Lind', role: 'patient', identityChecked: true,
  phone: '+46 701234567', type: 'PERSONAL_PIN_RESET' };

test('a PIN request: approve sends the code by SMS (not shown), reject is possible', async () => {
  auth.listPasswordResetRequests.mockResolvedValue([pinRequest]);
  auth.resetPassword.mockResolvedValue({ ok: true, type: 'PERSONAL_PIN_RESET', name: 'Nora Lind', username: 'SR-121',
    phone: '+46 701234567', smsSent: true, pinCode: null });
  auth.rejectResetRequest.mockResolvedValue({ ok: true });
  render(<PasswordResetRequests />);
  expect(await screen.findByText('SR-121 · Personal PIN reset')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Reject' })).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /reset password/i })).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Approve – send code' }));
  expect(await screen.findByText(/single-use activation code was sent by SMS/)).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Reject' }));
  expect(auth.rejectResetRequest).toHaveBeenCalledWith(9);
});
