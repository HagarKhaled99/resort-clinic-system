import { render, screen, fireEvent, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import HotelFrontDesk from './HotelFrontDesk';
import { login, listRoomAccounts } from '../../utils/auth';
import { localISOInDays } from '../../utils/dates';
import { hotelCheckIn } from '../../utils/hotel';
import { getPatients } from '../../utils/patientStore';

const openDesk = () => fireEvent.click(screen.getByRole('button', { name: /Front desk/ }));
/** Signed in, the page opens on the dashboard; most tests work on the front desk. */
const renderPage = ({ desk = true } = {}) => {
  render(<MemoryRouter><HotelFrontDesk /></MemoryRouter>);
  if (desk && screen.queryByRole('button', { name: /Front desk/ })) openDesk();
};

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
});

test('the hotel signs in on its own page (doctors and nurses are refused)', async () => {
  await login('nurse', '1234', 'nurse');
  renderPage();
  expect(screen.getByRole('heading', { name: /Hotel front desk/ })).toBeInTheDocument();
  fireEvent.change(screen.getByLabelText('Username'), { target: { value: 'nurse' } });
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: '1234' } });
  fireEvent.click(screen.getByRole('button', { name: 'Sign in' }));
  expect(await screen.findByRole('alert')).toHaveTextContent(/not a hotel account/);

  fireEvent.change(screen.getByLabelText('Username'), { target: { value: 'hotel' } });
  fireEvent.click(screen.getByRole('button', { name: 'Sign in' }));
  expect(await screen.findByRole('heading', { name: 'Clinic dashboard' })).toBeInTheDocument();
  openDesk();
  expect(await screen.findByRole('region', { name: 'Check in a guest' })).toBeInTheDocument();
});

test('the reception checks a guest in: the room login opens and the guest is in the room list', async () => {
  await login('hotel', '1234', 'hotel');
  renderPage();
  const form = screen.getByRole('region', { name: 'Check in a guest' });
  const field = (label, value) => fireEvent.change(within(form).getByLabelText(label), { target: { value } });
  field(/Full name/, 'Lea Wagner');
  field('Passport / ID number', 'U1234567');
  field('Date of birth', '1990-04-12');
  field('Gender', 'Female');
  field('Nationality', 'Austrian');
  field(/Phone/, '+43 6641234567');
  field('Hotel', 'DR');
  field('Room number', '207');
  field('Departure', localISOInDays(5));
  fireEvent.click(within(form).getByRole('button', { name: 'Check in' }));

  const done = await screen.findByText(/Lea Wagner is checked in to DR-207/);
  expect(done.closest('[role="status"]')).toHaveTextContent(/temporary password \d{6}/);
  // the clinic gets nothing at check-in
  expect(done.closest('[role="status"]')).toHaveTextContent(/only when a guest uses the clinic/);
  expect(getPatients().find((p) => p.name === 'Lea Wagner')).toBeUndefined();
  const rooms = screen.getByRole('region', { name: 'Rooms' });
  expect(await within(rooms).findByText('DR-207')).toBeInTheDocument();
  expect((await listRoomAccounts()).find((r) => r.roomId === 'DR-207').occupied).toBe(true);
});

test('the reception checks a whole family in to one room; the child is marked', async () => {
  await login('hotel', '1234', 'hotel');
  renderPage();
  const form = screen.getByRole('region', { name: 'Check in a guest' });
  const set = (scope, label, value) => fireEvent.change(within(scope).getByLabelText(label), { target: { value } });
  set(form, /Full name/, 'Lea Wagner');
  set(form, 'Passport / ID number', 'U1234567');
  set(form, 'Date of birth', '1990-04-12');
  set(form, 'Gender', 'Female');
  set(form, 'Nationality', 'Austrian');
  set(form, /Phone/, '+43 6641234567');
  set(form, 'Hotel', 'DR');
  set(form, 'Room number', '207');
  set(form, 'Departure', localISOInDays(5));

  fireEvent.click(within(form).getByRole('button', { name: /Add a person/ }));
  const child = within(form).getByRole('group', { name: 'Person 2' });
  set(child, /Full name/, 'Mia Wagner');
  set(child, 'Passport / ID number', 'U3456789');
  set(child, 'Date of birth', localISOInDays(-365 * 4));
  set(child, 'Gender', 'Female');
  set(child, 'Nationality', 'Austrian');
  expect(within(child).getByText('Child')).toBeInTheDocument();
  fireEvent.click(within(form).getByRole('button', { name: 'Check in' }));

  const done = await screen.findByText(/Lea Wagner, Mia Wagner are checked in to DR-207/);
  expect(done.closest('[role="status"]')).toHaveTextContent(/shared by the room/);
  const rooms = screen.getByRole('region', { name: 'Rooms' });
  expect(await within(rooms).findByText('Mia Wagner')).toBeInTheDocument();
  expect((await listRoomAccounts()).find((r) => r.roomId === 'DR-207').guestCount).toBe(2);
});

test('the reception checks a guest out and extends a stay', async () => {
  await login('hotel', '1234', 'hotel');
  window.confirm = jest.fn(() => true);
  renderPage();
  const rooms = screen.getByRole('region', { name: 'Rooms' });

  fireEvent.click(await within(rooms).findByRole('button', { name: 'Change the departure of SR-214' }));
  fireEvent.change(within(rooms).getByLabelText('New departure for SR-214'), { target: { value: localISOInDays(30) } });
  fireEvent.click(within(rooms).getByRole('button', { name: 'Save' }));
  expect(await within(rooms).findByText(/SR-214: the login now works until/)).toBeInTheDocument();

  fireEvent.click(within(rooms).getByRole('button', { name: 'Check out SR-214' }));
  expect(await within(rooms).findByText(/Anna Müller and 2 more checked out – room SR-214 is free/)).toBeInTheDocument();
  expect((await listRoomAccounts()).find((r) => r.roomId === 'SR-214').occupied).toBe(false);
});

test('a hotel reception only sees its own rooms, gives a new password and can switch to Arabic', async () => {
  await login('coralbay', '1234', 'hotel');
  window.confirm = jest.fn(() => true);
  const lea = { name: 'Lea Wagner', passport: 'U1234567', dateOfBirth: '1990-04-12', gender: 'Female', nationality: 'Austrian', phone: '+43 6641234567' };
  expect((await hotelCheckIn({ roomId: 'SR-330', guest: lea, arrivalDate: localISOInDays(0), departureDate: localISOInDays(3) })).message)
    .toMatch(/another hotel/);
  expect((await hotelCheckIn({ roomId: 'CB-108', guest: lea, arrivalDate: localISOInDays(0), departureDate: localISOInDays(3) })).ok).toBe(true);
  renderPage();
  expect(screen.getByRole('heading', { name: /Coral Bay Hotel/ })).toBeInTheDocument();
  const rooms = screen.getByRole('region', { name: 'Rooms' });
  expect(within(rooms).queryByText('SR-214')).not.toBeInTheDocument(); // another hotel's guest
  fireEvent.click(within(rooms).getByRole('button', { name: 'All' }));
  const first = (await within(rooms).findAllByText(/^CB-/))[0];
  expect(first).toBeInTheDocument();
  fireEvent.click(within(rooms).getByRole('button', { name: 'Occupied' }));
  const button = (await within(rooms).findAllByRole('button', { name: /New password for CB-/ }))[0];
  fireEvent.click(button);
  expect(await within(rooms).findByText(/new temporary password \d{6}/)).toBeInTheDocument();

  fireEvent.change(screen.getByLabelText('Interface language'), { target: { value: 'ar' } });
  expect(screen.getByRole('heading', { name: /مكتب الاستقبال/ })).toBeInTheDocument();
});

test('the hotel dashboard shows the clinic figures – numbers only, never a guest name', async () => {
  await login('sunrise', '1234', 'hotel');
  renderPage({ desk: false });
  expect(screen.getByRole('heading', { name: 'Clinic dashboard' })).toBeInTheDocument();
  const figures = await screen.findByRole('region', { name: 'Key figures' });
  // the same cards as the clinic's Monthly Statistics page
  ['Total cases', 'Follow-ups completed', 'Emergencies', 'Guests / staff'].forEach((title) =>
    expect(within(figures).getByText(title)).toBeInTheDocument());
  expect(screen.getByText('Your guests – Sunrise Resort')).toBeInTheDocument();
  expect(screen.getByText('Top prescribed medicines')).toBeInTheDocument();
  expect(screen.getByText(/no names and no guest's diagnosis/)).toBeInTheDocument();
  // the figures per room: its own hotel's rooms (SR-…), counts only
  const rooms = await screen.findByRole('article', { name: 'Statistics per room' });
  expect(within(rooms).getByRole('columnheader', { name: 'Visits' })).toBeInTheDocument();
  expect(within(rooms).queryByText(/^CB-|^DR-/)).not.toBeInTheDocument();
  expect(screen.queryByText(/Anna Müller/)).not.toBeInTheDocument();
});

test('a guest\'s "Forgot password?" reaches the hotel desk, and the reception gives the new password', async () => {
  const { requestPasswordReset } = await import('../../utils/auth');
  const { getPatient } = await import('../../utils/patientStore');
  await requestPasswordReset('SR-214', { phone: '+49 15122334455', checkInDate: getPatient(1).arrivalDate });
  await login('sunrise', '1234', 'hotel');
  renderPage({ desk: false });
  expect(await screen.findByTitle('Password requests waiting')).toHaveTextContent('1');
  openDesk();
  const panel = await screen.findByRole('region', { name: 'Password reset requests' });
  expect(within(panel).getByText(/Call/)).toHaveTextContent('+49 15122334455');
  fireEvent.click(within(panel).getByRole('button', { name: /reset password/i }));
  expect(await within(panel).findByRole('status')).toHaveTextContent(/Temporary password for .*\d{6}/);
});

test('choosing the nationality fills in the country code and the language – both can still be changed', async () => {
  await login('hotel', '1234', 'hotel');
  renderPage();
  const form = screen.getByRole('region', { name: 'Check in a guest' });
  fireEvent.change(within(form).getByLabelText('Nationality'), { target: { value: 'Saudi' } });
  expect(within(form).getByLabelText(/Phone/)).toHaveValue('+966 ');
  expect(within(form).getByLabelText('Language')).toHaveValue('ar');
  // the guest bought an Egyptian SIM and prefers English
  fireEvent.change(within(form).getByLabelText(/Phone/), { target: { value: '+20 1001234567' } });
  fireEvent.change(within(form).getByLabelText('Language'), { target: { value: 'en' } });
  fireEvent.change(within(form).getByLabelText('Nationality'), { target: { value: 'Emirati' } });
  expect(within(form).getByLabelText(/Phone/)).toHaveValue('+20 1001234567');
  expect(within(form).getByLabelText('Language')).toHaveValue('en');
});

test('the passport / ID number is required for everybody in the room', async () => {
  await login('hotel', '1234', 'hotel');
  renderPage();
  const form = screen.getByRole('region', { name: 'Check in a guest' });
  expect(within(form).getByLabelText('Passport / ID number')).toBeRequired();
  fireEvent.click(within(form).getByRole('button', { name: /Add a person/ }));
  const second = within(form).getByRole('group', { name: 'Person 2' });
  expect(within(second).getByLabelText('Passport / ID number')).toBeRequired();
});
