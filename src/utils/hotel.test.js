import { localISO, localISOInDays } from './dates';
import { getCurrentUser, listRoomAccounts, login } from './auth';
import { hotelCheckIn, hotelCheckOut, hotelChangeDeparture, hotelRegisterEmployee, hotelRooms } from './hotel';
import { getPatient, getPatients, savePatient } from './patientStore';
import { addFollowUp, getFollowUpsForPatient } from './followUpStore';
import { loadRoomGuests } from './roomGuests';

// Ivan Petrov is in the demo data (id 2) – the hotel sends his passport details, not the clinic's id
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

test('a guest the clinic knows is linked (not copied) and logs in with the room and the chosen password', async () => {
  const before = getPatients().length;
  const result = await hotelCheckIn(stay('cb-108', { ...ivan, name: '  ivan   PETROV ' }, { password: 'sunny-sea' }));
  expect(result).toEqual(expect.objectContaining({
    ok: true, roomId: 'CB-108', hotel: 'Coral Bay Hotel', knownToClinic: ['Ivan Petrov'], temporaryPassword: null,
  }));
  expect(getPatients()).toHaveLength(before);
  expect(getPatient(2)).toEqual(expect.objectContaining({ placeOfStay: 'Coral Bay Hotel', room: '108', departureDate: localISOInDays(4) }));
  expect((await login('CB-108', 'sunny-sea', 'patient')).ok).toBe(true);
  expect((await loadRoomGuests())[0]).toEqual(expect.objectContaining({ name: '  ivan   PETROV '.trim(), patientId: 2 }));
  expect((await listRoomAccounts()).find((r) => r.roomId === 'CB-108').patientIds).toEqual([2]);
});

test('a new guest is NOT a clinic patient: no record at check-in, a temporary password, an unknown room gets its login', async () => {
  const before = getPatients().length;
  const result = await hotelCheckIn(stay('DR-305', lea));
  expect(result.knownToClinic).toEqual([]);
  expect(result.temporaryPassword).toMatch(/^\d{6}$/);
  expect(getPatients()).toHaveLength(before);
  expect((await login('dr-305', result.temporaryPassword, 'patient')).ok).toBe(true);
  // the clinic sees an occupied room – but not who is in it
  expect((await listRoomAccounts()).find((r) => r.roomId === 'DR-305'))
    .toEqual({ roomId: 'DR-305', occupied: true, checkOutDate: localISOInDays(4), patientIds: [], guestCount: 1 });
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
  expect(guests.find((g) => g.name === 'Mia Wagner')).toEqual(expect.objectContaining({ child: true, guardianName: 'Lea Wagner' }));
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
  expect(getPatient(2).departureDate).toBe(localISO()); // left early
});

test('an extended stay changes the departure of the login and of the clinic patients in the room', async () => {
  await hotelCheckIn(stay('SR-220', ivan, { password: 'abcd' }));
  const result = await hotelChangeDeparture('SR-220', localISOInDays(9));
  expect(result.ok).toBe(true);
  expect((await hotelRooms()).find((r) => r.roomId === 'SR-220').checkOutDate).toBe(localISOInDays(9));
  expect(getPatient(2).departureDate).toBe(localISOInDays(9));
});

test('a follow-up planned at the first visit shows in the room login once the hotel checks the guest in', async () => {
  const walkIn = savePatient({ ...lea, patientType: 'Guest' }); // the clinic registered and treated her first
  addFollowUp({ patientId: walkIn.id, date: localISOInDays(2), time: '19:00', reason: 'Check the skin', source: 'ENCOUNTER' });

  const result = await hotelCheckIn(stay('SR-220', lea, { password: 'lea-2026' }));
  expect(result.knownToClinic).toEqual(['Lea Wagner']);
  await login('SR-220', 'lea-2026', 'patient');
  const [me] = await loadRoomGuests();
  expect(me.patientId).toBe(walkIn.id);
  expect(getFollowUpsForPatient(me.patientId)).toEqual([
    expect.objectContaining({ date: localISOInDays(2), time: '19:00', reason: 'Check the skin', status: 'Upcoming' }),
  ]);
});

test('the hotel registers an employee: phone number = username, temporary password works', async () => {
  const sara = { name: 'Sara Hassan', passport: 'A23456789', dateOfBirth: '1999-11-20', gender: 'Female', nationality: 'Egyptian', phone: '+20 1001234567' };
  const created = await hotelRegisterEmployee({ person: sara, room: '305' });
  expect(created).toEqual(expect.objectContaining({ ok: true, username: '+201001234567', patientId: 3, newPatientRecord: false }));
  expect((await login('+201001234567', created.temporaryPassword, 'patient')).user.patientId).toBe(3);

  expect((await hotelRegisterEmployee({ person: sara })).message).toMatch(/already has a portal account/);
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
      text: async () => JSON.stringify({ roomId: 'SR-220', hotel: 'Sunrise Resort', guestName: 'Lea Wagner', guests: ['Lea Wagner'], knownToClinic: [] }),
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
