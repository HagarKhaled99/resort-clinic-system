import {
  login, logout, getCurrentUser, isPatient, createPatientAccount, homePathFor,
} from './auth';
import { getToken } from './api';

const ORIGINAL_ENV = process.env.REACT_APP_API_URL;

// Start every test logged out, in demo mode
beforeEach(() => {
  sessionStorage.clear();
  localStorage.clear();
  delete process.env.REACT_APP_API_URL;
});

afterAll(() => {
  if (ORIGINAL_ENV === undefined) delete process.env.REACT_APP_API_URL;
  else process.env.REACT_APP_API_URL = ORIGINAL_ENV;
});

describe('demo mode (no backend)', () => {
  test('logs in the doctor with the right password', async () => {
    const result = await login('doctor', '1234', 'doctor');
    expect(result.ok).toBe(true);
    expect(getCurrentUser().role).toBe('doctor');
  });

  test('rejects a wrong password', async () => {
    expect((await login('doctor', 'wrong', 'doctor')).ok).toBe(false);
    expect(getCurrentUser()).toBeNull();
  });

  test('rejects a nurse account on the doctor tab', async () => {
    expect((await login('nurse', '1234', 'doctor')).ok).toBe(false);
  });

  test('the demo patient logs in on the patient tab and lands on the portal', async () => {
    const result = await login('patient', '1234', 'patient');
    expect(result.ok).toBe(true);
    expect(isPatient()).toBe(true);
    expect(getCurrentUser().patientId).toBe(1);
    expect(homePathFor('patient')).toBe('/portal');
  });

  test('logout clears the user', async () => {
    await login('nurse', '1234', 'nurse');
    logout();
    expect(getCurrentUser()).toBeNull();
  });

  test('nurse creates a patient account: phone = username, temporary password works', async () => {
    const created = await createPatientAccount({ id: 3, name: 'Sara Hassan', phone: '+20 1001234567' });
    expect(created.ok).toBe(true);
    expect(created.username).toBe('+201001234567');
    expect(created.temporaryPassword).toMatch(/^\d{6}$/);

    const result = await login('+201001234567', created.temporaryPassword, 'patient');
    expect(result.ok).toBe(true);
    expect(getCurrentUser().patientId).toBe(3);

    const again = await createPatientAccount({ id: 3, name: 'Sara Hassan', phone: '+20 1001234567' });
    expect(again.ok).toBe(false);
  });
});

describe('backend mode (REACT_APP_API_URL set, fetch mocked)', () => {
  beforeEach(() => {
    process.env.REACT_APP_API_URL = 'http://localhost:8080';
  });
  afterEach(() => {
    delete global.fetch;
  });

  test('calls POST /api/auth/login and keeps the token', async () => {
    global.fetch = jest.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: () => Promise.resolve(JSON.stringify({
        token: 'abc.def.ghi',
        user: { id: 1, name: 'Dr. Mena', username: 'doctor', role: 'doctor' },
      })),
    });

    const result = await login('Doctor ', '1234', 'doctor');

    expect(result.ok).toBe(true);
    expect(global.fetch).toHaveBeenCalledWith('http://localhost:8080/api/auth/login', expect.objectContaining({
      method: 'POST',
      body: JSON.stringify({ username: 'doctor', password: '1234', role: 'doctor' }),
    }));
    expect(getToken()).toBe('abc.def.ghi');
    expect(getCurrentUser().name).toBe('Dr. Mena');
  });

  test('shows the backend error message', async () => {
    global.fetch = jest.fn().mockResolvedValue({
      ok: false,
      status: 401,
      text: () => Promise.resolve(JSON.stringify({ message: 'Wrong username or password.' })),
    });
    const result = await login('doctor', 'nope', 'doctor');
    expect(result).toEqual({ ok: false, message: 'Wrong username or password.' });
  });

  test('explains when the server cannot be reached', async () => {
    global.fetch = jest.fn().mockRejectedValue(new TypeError('Failed to fetch'));
    const result = await login('doctor', '1234', 'doctor');
    expect(result.ok).toBe(false);
    expect(result.message).toMatch(/cannot reach the server/i);
  });
});
