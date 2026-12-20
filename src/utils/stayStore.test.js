import { hotelCheckIn, hotelCheckOut } from './hotel';
import { listStays } from './stayStore';
import { findRoomGuests, registerRoomGuest } from './roomGuests';
import { localISOInDays } from './dates';

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  delete process.env.REACT_APP_API_URL; // demo mode
});

const lea = { name: 'Lea Wagner', passport: 'U1234567', dateOfBirth: '1990-04-12', gender: 'Female', nationality: 'Austrian', phone: '+43 6641234567' };
const stay = (roomId, departure) => ({ roomId, guest: lea, arrivalDate: localISOInDays(0), departureDate: departure, password: 'sunny' });

test('the demo starts with Anna, her husband and their daughter in SR-214 and Anna\'s stay from last year', async () => {
  // the clinic sees only its patients: Anna (her husband and daughter have not used the clinic)
  expect((await listStays('current')).map((s) => s.guestName)).toEqual(['Anna Müller']);
  expect((await listStays('current', { everyone: true })).map((s) => s.guestName).sort())
    .toEqual(['Anna Müller', 'Lena Müller', 'Markus Müller']);
  expect((await listStays('current', { everyone: true })).find((s) => s.guestName === 'Lena Müller'))
    .toEqual(expect.objectContaining({ child: true, guardianStayId: 2 }));
  expect(await listStays('checked-out')).toEqual([expect.objectContaining({ room: 'SR-118', guestName: 'Anna Müller' })]);
});

test('check-out keeps the stay as a checked-out guest; a returning patient gets a second stay', async () => {
  await hotelCheckIn(stay('DR-501', localISOInDays(5)));
  expect((await listStays('current')).map((s) => s.room)).not.toContain('DR-501'); // not a clinic patient
  expect((await listStays('current', { everyone: true })).map((s) => s.room)).toContain('DR-501');

  // Lea walks in to the clinic during the stay: now she is a patient
  const [guest] = (await findRoomGuests('DR-501')).guests;
  const { patientId } = await registerRoomGuest('DR-501', guest);
  expect((await listStays('current')).map((s) => s.room)).toContain('DR-501');

  await hotelCheckOut('DR-501'); // five days early
  const [left] = await listStays('checked-out');
  expect(left).toEqual(expect.objectContaining({ room: 'DR-501', guestName: 'Lea Wagner', checkOutType: 'EARLY', patientId }));

  const again = await hotelCheckIn(stay('CB-230', localISOInDays(2)));
  expect(again.knownToClinic).toEqual(['Lea Wagner']);
  const leas = (await listStays('all')).filter((s) => String(s.patientId) === String(patientId));
  expect(leas.map((s) => s.room).sort()).toEqual(['CB-230', 'DR-501']);
});
