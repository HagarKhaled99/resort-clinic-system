import { act, render, screen } from '@testing-library/react';
import PasswordResetRequests from './PasswordResetRequests';
import { login, requestPasswordReset } from '../../utils/auth';

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  delete process.env.REACT_APP_API_URL; // demo mode
  await login('nurse', '1234', 'nurse');
});

test('a request sent while the nurse page is open appears without reloading the page', async () => {
  render(<PasswordResetRequests showEmpty />);
  expect(await screen.findByText(/no password requests/i)).toBeInTheDocument();

  // The guest of room SR-214 presses "Forgot password?" on the login page
  await act(async () => {
    await requestPasswordReset('SR-214');
  });

  expect(await screen.findByRole('button', { name: /reset password/i })).toBeInTheDocument();
});

test('the list is checked again every 10 seconds (request from another device or tab)', async () => {
  jest.useFakeTimers();
  try {
    render(<PasswordResetRequests showEmpty />);
    await act(async () => {
      await Promise.resolve();
    });
    // Saved by another tab: no event in this tab
    localStorage.setItem('resortClinicPasswordResetRequests', JSON.stringify([
      { id: 1, username: 'SR-214', name: 'Anna Müller', role: 'patient', requestedAt: new Date().toISOString() },
    ]));
    expect(screen.queryByRole('button', { name: /reset password/i })).not.toBeInTheDocument();
    await act(async () => {
      jest.advanceTimersByTime(10000);
    });
    expect(screen.getByRole('button', { name: /reset password/i })).toBeInTheDocument();
  } finally {
    jest.useRealTimers();
  }
});
