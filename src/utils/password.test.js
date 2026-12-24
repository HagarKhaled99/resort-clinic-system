import {
  login, logout, getCurrentUser, changePassword, requestPasswordReset, listPasswordResetRequests, resetPassword,
} from './auth';


beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  delete process.env.REACT_APP_API_URL; // demo mode
});

test('a logged-in user changes their password', async () => {
  await login('nurse', '1234', 'nurse');
  expect((await changePassword('wrong', 'abcd')).ok).toBe(false);
  expect((await changePassword('1234', 'ab')).ok).toBe(false);
  expect((await changePassword('1234', 'sea-breeze')).ok).toBe(true);
  logout();
  expect((await login('nurse', '1234', 'nurse')).ok).toBe(false);
  expect((await login('nurse', 'sea-breeze', 'nurse')).ok).toBe(true);
});

test('an unknown username gets the same answer and creates no request', async () => {
  const answer = await requestPasswordReset('nobody');
  expect(answer.ok).toBe(true);
  await login('doctor', '1234', 'doctor');
  expect(await listPasswordResetRequests()).toEqual([]);
});

test('the doctor resets the nurse; the nurse must choose a new password', async () => {
  await requestPasswordReset('nurse');
  await requestPasswordReset('nurse'); // no duplicate

  await login('nurse', '1234', 'nurse');
  expect(await listPasswordResetRequests()).toEqual([]); // the nurse cannot reset staff
  logout();

  await login('doctor', '1234', 'doctor');
  const [request] = await listPasswordResetRequests();
  const result = await resetPassword(request.id);
  expect(result.temporaryPassword).toMatch(/^\d{6}$/);
  expect(await listPasswordResetRequests()).toEqual([]);
  logout();

  const signIn = await login('nurse', result.temporaryPassword, 'nurse');
  expect(signIn.user.mustChangePassword).toBe(true);
  await changePassword(result.temporaryPassword, 'my-own');
  expect(getCurrentUser().mustChangePassword).toBe(false);
});

test('a hotel guest is sent to the e-mail code – no request reaches the hotel or the clinic', async () => {
  for (const typed of ['sr-214', 'sr214', 'anna  müller', 'CB-108']) {
    const answer = await requestPasswordReset(typed);
    expect(answer.ok).toBe(false);
    expect(answer.message).toMatch(/a code comes by e-mail/);
  }
  await login('sunrise', '1234', 'hotel');
  expect(await listPasswordResetRequests()).toEqual([]);
  await login('doctor', '1234', 'doctor');
  expect(await listPasswordResetRequests()).toEqual([]);
});

test('a guest signs in with their name; on a staff tab they are told to use the Patient tab', async () => {
  expect((await login('Anna Müller', '1234', 'patient')).user.roomId).toBe('SR-214');
  logout();
  expect((await login('sr214', '1234', 'patient')).ok).toBe(true);
  logout();
  const wrongTab = await login('Anna Müller', '1234', 'doctor');
  expect(wrongTab.ok).toBe(false);
  expect(wrongTab.message).toMatch(/Patient tab and sign in with room SR-214/);
});

