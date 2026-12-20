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

test('the nurse resets a guest room password', async () => {
  await requestPasswordReset('sr-214');
  await login('nurse', '1234', 'nurse');
  const [request] = await listPasswordResetRequests();
  expect(request.username).toBe('SR-214');
  const result = await resetPassword(request.id);
  logout();
  expect((await login('SR-214', result.temporaryPassword, 'patient')).user.mustChangePassword).toBe(true);
});

test('a guest may type their name or the room without the dash', async () => {
  await requestPasswordReset('anna  müller'); // Anna is checked in to SR-214
  await requestPasswordReset('sr214'); // same account: no second request
  await login('nurse', '1234', 'nurse');
  const list = await listPasswordResetRequests();
  expect(list.map((r) => r.username)).toEqual(['SR-214']);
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
