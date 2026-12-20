import {
  login, logout, getCurrentUser, isPatient, createPatientAccount, homePathFor,
  listRoomAccounts, checkInRoom, checkOutRoom,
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

  test('the demo guest logs in with the room number and lands on the portal', async () => {
    const result = await login('sr-214', '1234', 'patient');
    expect(result.ok).toBe(true);
    expect(isPatient()).toBe(true);
    expect(getCurrentUser()).toEqual(expect.objectContaining({ roomId: 'SR-214', patientId: 1, name: 'Anna Müller' }));
    expect(homePathFor('patient')).toBe('/portal');
  });

  test('an empty room cannot log in and a room is refused on the staff tab', async () => {
    expect((await login('CB-108', '', 'patient')).message).toMatch(/not active/);
    expect((await login('SR-214', '1234', 'nurse')).ok).toBe(false);
  });

  test('logout clears the user', async () => {
    await login('nurse', '1234', 'nurse');
    logout();
    expect(getCurrentUser()).toBeNull();
  });

  test('staff patients (no hotel room) get a phone account: phone = username, temporary password works', async () => {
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

describe('room accounts (check-in / check-out)', () => {
  const ivan = { id: 2, name: 'Ivan Petrov' };
  const inDays = (n) => {
    const d = new Date();
    d.setDate(d.getDate() + n);
    return d.toISOString().slice(0, 10);
  };

  test('check-in links the guest, the guest logs in with the room and the chosen password', async () => {
    const result = await checkInRoom('cb-108', { patient: ivan, password: 'sunny-sea', checkOutDate: inDays(4) });
    expect(result).toEqual(expect.objectContaining({ ok: true, roomId: 'CB-108', temporaryPassword: null }));
    expect((await login('CB-108', 'sunny-sea', 'patient')).user.patientId).toBe(2);
  });

  test('without a password the clinic generates a temporary one', async () => {
    const result = await checkInRoom('CB-119', { patient: ivan, checkOutDate: inDays(2) });
    expect(result.temporaryPassword).toMatch(/^\d{6}$/);
    expect((await login('cb-119', result.temporaryPassword, 'patient')).ok).toBe(true);
  });

  test('check-out resets the guest to null and logs the guest out', async () => {
    await checkInRoom('CB-108', { patient: ivan, password: 'abcd', checkOutDate: inDays(4) });
    await login('CB-108', 'abcd', 'patient');
    await checkOutRoom('CB-108');

    expect(getCurrentUser()).toBeNull();
    expect((await login('CB-108', 'abcd', 'patient')).ok).toBe(false);
    const room = (await listRoomAccounts()).find((r) => r.roomId === 'CB-108');
    expect(room).toEqual(expect.objectContaining({ occupied: false, patientId: null }));
  });

  test('an occupied room and a second room for the same guest are refused', async () => {
    expect((await checkInRoom('SR-214', { patient: ivan, password: 'abcd', checkOutDate: inDays(3) })).ok).toBe(false);
    await checkInRoom('CB-108', { patient: ivan, password: 'abcd', checkOutDate: inDays(3) });
    const again = await checkInRoom('CB-119', { patient: ivan, password: 'abcd', checkOutDate: inDays(3) });
    expect(again.message).toMatch(/already checked in to room CB-108/);
  });

  test('after the departure day the room is checked out automatically', async () => {
    await checkInRoom('DR-101', { patient: ivan, password: 'abcd', checkOutDate: inDays(0) });
    const rooms = JSON.parse(localStorage.getItem('resortClinicRoomAccounts'));
    rooms.find((r) => r.roomId === 'DR-101').checkOutDate = inDays(-1); // pretend the stay ended yesterday
    localStorage.setItem('resortClinicRoomAccounts', JSON.stringify(rooms));

    expect((await login('DR-101', 'abcd', 'patient')).ok).toBe(false);
    expect((await listRoomAccounts()).find((r) => r.roomId === 'DR-101').patientId).toBeNull();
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
