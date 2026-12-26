import { hotelCheckIn, hotelCheckOut } from './hotel';
import { allStays } from './stayStore';
import { findRoomGuests } from './roomGuests';
import { localISOInDays } from './dates';

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  delete process.env.REACT_APP_API_URL; // demo mode
});

const lea = { name: 'Lea Wagner', passport: 'U1234567', dateOfBirth: '1990-04-12', gender: 'Female', nationality: 'Austrian', phone: '+43 6641234567' };
const stay = (roomId, departure) => ({ roomId, guest: lea, arrivalDate: localISOInDays(0), departureDate: departure, password: 'sunny' });

const inRoomNow = () => allStays().filter((s) => !s.checkedOutAt);

test('the demo starts with Anna, her husband and their daughter in SR-214 – hotel data without any link to the clinic', () => {
  expect(inRoomNow().map((s) => s.guestName).sort()).toEqual(['Anna Müller', 'Lena Müller', 'Markus Müller']);
  expect(allStays().filter((s) => s.checkedOutAt)).toEqual([expect.objectContaining({ room: 'SR-118', guestName: 'Anna Müller' })]);
  expect(JSON.stringify(allStays())).not.toMatch(/patient/i);
});

test('check-out keeps the stay; the clinic no longer finds the guest in the room', async () => {
  await hotelCheckIn(stay('DR-501', localISOInDays(5)));
  expect((await findRoomGuests('DR-501')).guests).toHaveLength(1);
  await hotelCheckOut('DR-501'); // five days early
  expect(allStays().find((s) => s.room === 'DR-501')).toEqual(expect.objectContaining({ guestName: 'Lea Wagner', checkOutType: 'EARLY' }));
  expect((await findRoomGuests('DR-501')).ok).toBe(false);
  expect((await hotelCheckIn(stay('CB-230', localISOInDays(2)))).ok).toBe(true); // a second stay
});
