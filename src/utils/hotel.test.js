import { localISO, localISOInDays } from './dates';
import { getCurrentUser, login } from './auth';
import { hotelCheckIn, hotelCheckOut, hotelChangeDeparture, hotelRegisterEmployee, hotelRooms } from './hotel';
import { getPatient, getPatients } from './patientStore';
import { findRoomGuests, loadRoomGuests } from './roomGuests';

// Ivan Petrov is also a clinic patient in the demo data (id 2) – the hotel must never find that out
const ivan = { name: 'Ivan Petrov', passport: '752184396', dateOfBirth: '1974-07-02', gender: 'Male', nationality: 'Russian', phone: '+7 9123456677', language: 'ru' };
const lea = { name: 'Lea Wagner', passport: 'U1234567', dateOfBirth: '1990-04-12', gender: 'Female', nationality: 'Austrian', phone: '+43 6641234567' };
const stay = (roomId, guest, extra = {}) => ({
  roomId, guest, arrivalDate: localISO(), departureDate: localISOInDays(4), ...extra,
});

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  delete process.env.REACT_APP_API_URL;
});

test('the hotel never learns that a guest is a clinic patient, and check-in changes nothing at the clinic', async () => {
  const before = JSON.stringify(getPatients());
  const result = await hotelCheckIn(stay('cb-108', { ...ivan, name: '  ivan   PETROV ' }, { password: 'sunny-sea' }));
  expect(result).toEqual(expect.objectContaining({ ok: true, roomId: 'CB-108', hotel: 'Coral Bay Hotel', temporaryPassword: null }));
  expect(JSON.stringify(result)).not.toMatch(/clinic|patient/i);
  expect(JSON.stringify(getPatients())).toBe(before);
  expect(JSON.stringify(await hotelRooms())).not.toMatch(/patient/i);
  // same name (even the same birthday and passport): never joined with his record automatically
  expect((await login('CB-108', 'sunny-sea', 'patient')).ok).toBe(true);
  expect((await loadRoomGuests())[0]).toEqual(expect.objectContaining({ name: 'ivan   PETROV', patientId: null, registered: false }));
});

test('a new guest is NOT a clinic patient: no record at check-in, a temporary password, an unknown room gets its login', async () => {
  const before = getPatients().length;
  const result = await hotelCheckIn(stay('DR-305', lea));
  expect(result.temporaryPassword).toMatch(/^\d{6}$/);
  expect(getPatients()).toHaveLength(before);
  expect((await login('dr-305', result.temporaryPassword, 'patient')).ok).toBe(true);
  // the clinic gets the name and the room number, nothing else (no birthday, passport, phone or stay dates)
  const { guests } = await findRoomGuests('DR-305');
  expect(guests.map(({ name, room, patientId }) => ({ name, room, patientId }))).toEqual([{ name: 'Lea Wagner', room: 'DR-305', patientId: null }]);
  expect(JSON.stringify(guests)).not.toMatch(/1990|U1234567|6641234567|departure|Austrian/i);
});

test('the whole family is checked in; the child gets the main guest as parent and nobody becomes a patient', async () => {
  const before = getPatients().length;
  const husband = { name: 'Paul Wagner', passport: 'U2345678', dateOfBirth: '1988-02-01', gender: 'Male', nationality: 'Austrian' };
  const child = { name: 'Mia Wagner', passport: 'U3456789', dateOfBirth: localISOInDays(-365 * 5), gender: 'Female', nationality: 'Austrian' };
  const result = await hotelCheckIn(stay('SR-220', lea, { companions: [husband, child], password: 'family' }));
  expect(result.guests).toEqual(['Lea Wagner', 'Paul Wagner', 'Mia Wagner']);
  expect(getPatients()).toHaveLength(before);

  const room = (await hotelRooms()).find((r) => r.roomId === 'SR-220');
  expect(room).toEqual(expect.objectContaining({ occupied: true, guestName: 'Lea Wagner', guestCount: 3 }));
  expect(room.guests).toEqual([
    { name: 'Lea Wagner', child: false }, { name: 'Paul Wagner', child: false }, { name: 'Mia Wagner', child: true },
  ]);
  await login('SR-220', 'family', 'patient');
  const guests = await loadRoomGuests();
  // the clinic is not told who is a child or whose child: the parents tell it when they register
  expect(guests.find((g) => g.name === 'Mia Wagner')).toEqual(expect.objectContaining({ child: false, guardianPatientId: null }));
  // anybody in the room can sign in with their own name
  expect((await login('Paul Wagner', 'family', 'patient')).ok).toBe(true);
});

test('a child cannot be the main guest, and nobody is entered twice', async () => {
  const child = { name: 'Mia Wagner', passport: 'U3456789', dateOfBirth: localISOInDays(-365 * 5), gender: 'Female', nationality: 'Austrian', phone: '+43 6641234567' };
  expect((await hotelCheckIn(stay('SR-220', child))).message).toMatch(/must be an adult/);
  expect((await hotelCheckIn(stay('SR-220', lea, { companions: [lea] }))).message).toMatch(/entered twice/);
  expect((await hotelCheckIn(stay('SR-220', lea, { companions: [{ name: 'X' }] }))).message).toMatch(/^X: Enter the full name/);
  // the passport / ID number: required, and never twice
  expect((await hotelCheckIn(stay('SR-220', { ...lea, passport: '' }))).message).toMatch(/passport \/ ID number/);
  expect((await hotelCheckIn(stay('SR-220', { ...lea, passport: 'AB1' }))).message).toMatch(/5 to 20/);
  const twin = { ...lea, name: 'Anna Wagner', passport: 'u 123-4567' };
  expect((await hotelCheckIn(stay('SR-220', lea, { companions: [twin] }))).message).toMatch(/U1234567 is entered twice/);
});

test('wrong rooms, dates and a busy room are refused', async () => {
  expect((await hotelCheckIn(stay('XX-101', lea))).message).toMatch(/Unknown hotel code/);
  expect((await hotelCheckIn(stay('214', lea))).message).toMatch(/SR-214/);
  expect((await hotelCheckIn(stay('SR-220', { ...lea, phone: '' }))).message).toMatch(/phone number is needed/);
  expect((await hotelCheckIn(stay('SR-220', lea, { arrivalDate: localISOInDays(1) }))).message).toMatch(/arrival day/);
  expect((await hotelCheckIn(stay('SR-220', lea, { departureDate: localISOInDays(-1) }))).message).toMatch(/past/);
  expect((await hotelCheckIn(stay('SR-214', ivan))).message).toMatch(/still occupied by Anna Müller/);
  await hotelCheckIn(stay('CB-108', ivan, { password: 'abcd' }));
  expect((await hotelCheckIn(stay('CB-119', ivan, { password: 'abcd' }))).message).toMatch(/already checked in to room CB-108/);
  expect((await hotelCheckIn(stay('CB-119', lea, { companions: [{ ...ivan, phone: '' }] }))).message)
    .toMatch(/Ivan Petrov is already checked in to room CB-108/);
});

test('check-out ends the login at once, frees the room and logs the guest out', async () => {
  await hotelCheckIn(stay('CB-108', ivan, { password: 'abcd' }));
  await login('CB-108', 'abcd', 'patient');
  expect((await hotelCheckOut('CB-108')).ok).toBe(true);

  expect(getCurrentUser()).toBeNull();
  expect((await login('CB-108', 'abcd', 'patient')).ok).toBe(false);
  expect((await hotelRooms()).find((r) => r.roomId === 'CB-108')).toEqual(expect.objectContaining({ occupied: false, guestCount: 0 }));
});

test('an extended stay changes the login, not the clinic record', async () => {
  await hotelCheckIn(stay('SR-220', ivan, { password: 'abcd' }));
  const result = await hotelChangeDeparture('SR-220', localISOInDays(9));
  expect(result.ok).toBe(true);
  expect((await hotelRooms()).find((r) => r.roomId === 'SR-220').checkOutDate).toBe(localISOInDays(9));
  expect(getPatient(2).departureDate).not.toBe(localISOInDays(9));
});

test('the hotel registers an employee: phone number = username, temporary password works', async () => {
  const sara = { name: 'Sara Hassan', passport: 'A23456789', dateOfBirth: '1999-11-20', gender: 'Female', nationality: 'Egyptian', phone: '+20 1001234567' };
  const created = await hotelRegisterEmployee({ person: sara, room: '305' });
  expect(created).toEqual(expect.objectContaining({ ok: true, username: '+201001234567' }));
  expect(JSON.stringify(created)).not.toMatch(/patient/i); // Sara Hassan is a clinic patient: the hotel is not told
  expect((await login('+201001234567', created.temporaryPassword, 'patient')).ok).toBe(true);
  expect(await loadRoomGuests()).toEqual([expect.objectContaining({ name: 'Sara Hassan', patientId: null })]);

  expect((await hotelRegisterEmployee({ person: sara })).message).toMatch(/already exists/);
  expect((await hotelRegisterEmployee({ person: { ...sara, phone: '' } })).message).toMatch(/phone number/);
});

describe('with the backend', () => {
  const realFetch = global.fetch;
  afterEach(() => {
    global.fetch = realFetch;
    delete process.env.REACT_APP_API_URL;
  });

  test('check-in sends the guest and the stay to POST /api/hotel/check-in', async () => {
    process.env.REACT_APP_API_URL = 'http://localhost:8080';
    global.fetch = jest.fn().mockResolvedValue({
      ok: true, status: 200,
      text: async () => JSON.stringify({ roomId: 'SR-220', hotel: 'Sunrise Resort', guestName: 'Lea Wagner', guests: ['Lea Wagner'] }),
    });
    const result = await hotelCheckIn(stay('sr-220', lea));
    expect(result).toEqual(expect.objectContaining({ ok: true, guests: ['Lea Wagner'] }));
    const [url, options] = global.fetch.mock.calls[0];
    expect(url).toBe('http://localhost:8080/api/hotel/check-in');
    expect(JSON.parse(options.body)).toEqual({
      roomId: 'SR-220', arrivalDate: localISO(), departureDate: localISOInDays(4), password: null, email: null, companions: [],
      guest: { fullName: 'Lea Wagner', dateOfBirth: '1990-04-12', sex: 'FEMALE', nationality: 'Austrian',
        phone: '+43 6641234567', address: null, language: null, passportNumber: 'U1234567', noPassportReason: null, email: null },
    });
  });
});

describe('the no-passport exception', () => {
  const adult = { name: 'Noura Saleh', passport: 'K1234567', dateOfBirth: '1987-05-03', gender: 'Female', nationality: 'Saudi', phone: '+966 512345678' };
  const baby = { name: 'Fahad Saleh', passport: '', noPassport: true, noPassportReason: '', dateOfBirth: '2025-02-01', gender: 'Male', nationality: 'Saudi', phone: '' };

  test('without a passport a reason and a phone number are needed', async () => {
    const base = { roomId: 'DR-430', arrivalDate: localISO(), departureDate: localISOInDays(3) };
    let r = await hotelCheckIn({ ...base, guest: adult, companions: [baby] });
    expect(r.ok).toBe(false);
    expect(r.message).toMatch(/why Fahad Saleh has no passport/);
    r = await hotelCheckIn({ ...base, guest: adult, companions: [{ ...baby, noPassportReason: 'On the mother\'s passport' }] });
    expect(r.message).toMatch(/phone number for Fahad Saleh/);
    r = await hotelCheckIn({ ...base, guest: adult, companions: [{ ...baby, noPassportReason: 'On the mother\'s passport', phone: '+966 512345678' },
      { ...baby, name: 'Omar Saleh', dateOfBirth: '2021-01-01', noPassportReason: 'On the mother\'s passport', phone: '+966 512345678' }] });
    expect(r.ok).toBe(true); // two people without passports are not "the same passport twice"
  });
});

test('the reception cannot check in with details that cannot be true', async () => {
  await login('hotel', '1234', 'hotel');
  const tryWith = async (person, dates = {}) => (await hotelCheckIn({ ...stay('DR-207', { ...lea, ...person }), ...dates })).message;
  expect(await tryWith({ dateOfBirth: '1700-04-12' })).toMatch(/nobody is older than 120 years/);
  expect(await tryWith({ dateOfBirth: localISOInDays(1) })).toMatch(/cannot be in the future/);
  expect(await tryWith({ name: '12345' })).toMatch(/written with letters/);
  expect(await tryWith({}, { departureDate: '2199-01-01' })).toMatch(/check the departure date/);
  expect(await tryWith({}, { departureDate: localISOInDays(400) })).toMatch(/not longer than one year/);
  expect(await tryWith({}, { arrivalDate: '1700-01-01' })).toMatch(/arrival date/);
  expect(await tryWith({}, { email: 'lea@example' })).toMatch(/e-mail/);
  expect((await hotelRooms()).find((r) => r.roomId === 'DR-207')?.occupied || false).toBe(false);

  expect((await hotelCheckIn(stay('DR-207', lea))).ok).toBe(true);
  expect((await hotelChangeDeparture('DR-207', '2199-01-01')).message).toMatch(/check the departure date/);
});
