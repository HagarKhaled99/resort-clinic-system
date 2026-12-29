import { localISO } from '../../utils/dates';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import PatientPortal from './PatientPortal';

const renderPortal = (path = '/portal') => render(
  <MemoryRouter initialEntries={[path]}>
    <Routes><Route path="/portal/*" element={<PatientPortal />} /></Routes>
  </MemoryRouter>,
);
import { login } from '../../utils/auth';
import { addFollowUp, markMissed, getFollowUp, getFollowUpsForPatient } from '../../utils/followUpStore';
import { getPatients } from '../../utils/patientStore';

const inDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return localISO(d);
};

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('SR-214', '1234', 'patient'); // room SR-214: Anna Müller, patient 1
});

test('the patient sees only their own appointments', () => {
  addFollowUp({ patientId: 2, date: inDays(3), time: '18:00', reason: 'Someone else' });
  renderPortal();
  expect(screen.getByText('Hello, Anna')).toBeInTheDocument();
  expect(screen.getByText(/Sunrise Resort/)).toBeInTheDocument(); // room SR-214 · Sunrise Resort
  // Anna's demo follow-up: in "Your next visit" and in the list
  expect(screen.getAllByText(/Ankle swelling review/)).toHaveLength(2);
  expect(screen.queryByText('Someone else')).not.toBeInTheDocument();
});

const dayName = (iso) => new Date(`${iso}T12:00:00`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' });

test('booking opens its own screen and the request appears in "Your appointments"', async () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: /book an appointment/i }));
  expect(screen.getByRole('heading', { name: 'Book an appointment' })).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: dayName(inDays(4)) }));
  fireEvent.click(screen.getByRole('button', { name: '10:00' }));
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'Sunburn on shoulders' } });
  fireEvent.click(screen.getByRole('button', { name: /send request/i }));

  // back on the home screen
  expect(await screen.findByRole('status')).toHaveTextContent(/request sent .* at 10:00/i);
  expect(await screen.findByText('10:00 · Sunburn on shoulders')).toBeInTheDocument();
  expect(screen.getByText('Waiting for the nurse to confirm')).toBeInTheDocument();
});

test('the back arrow returns to the home screen', () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: /book an appointment/i }));
  fireEvent.click(screen.getByRole('button', { name: 'Back' }));
  expect(screen.getByText('Your appointments')).toBeInTheDocument();
});

test('the emergency form is one click away; the photo is optional', () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: /report an emergency/i }));
  expect(screen.getByLabelText('Emergency type')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Add photo (optional)' })).toBeInTheDocument();
  fireEvent.change(screen.getByLabelText('Emergency type'), { target: { value: 'Allergic reaction' } });
  expect(screen.getByLabelText('Photo of the incident')).toBeInTheDocument();
  expect(screen.getByLabelText('Phone number')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: /send the report to the doctor/i })).toBeInTheDocument();
});

test('the patient can change the language of the portal', () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: 'DE' }));
  expect(screen.getByText('Hallo, Anna')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: /termin buchen/i })).toBeInTheDocument();
  expect(localStorage.getItem('resortClinicLanguage')).toBe('de'); // remembered, also for the login page

  fireEvent.click(screen.getByRole('button', { name: 'ع' }));
  expect(screen.getByText('مواعيدك').closest('.portal')).toHaveAttribute('dir', 'rtl');
});

test('a missed appointment can be booked again from the portal', async () => {
  const { followUp } = addFollowUp({ patientId: 1, date: inDays(-2), time: '10:30', reason: 'Wound check' });
  markMissed(followUp.id);
  renderPortal();
  expect(screen.getByText('Missed appointments')).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Book again' }));
  expect(screen.getByText('Booking again: Wound check')).toBeInTheDocument();
  expect(screen.queryByLabelText('Reason')).not.toBeInTheDocument(); // same reason as before
  fireEvent.click(screen.getByRole('button', { name: dayName(inDays(3)) }));
  fireEvent.click(screen.getByRole('button', { name: '18:30' }));
  fireEvent.click(screen.getByRole('button', { name: /send request/i }));

  expect(await screen.findByRole('status')).toHaveTextContent(/request sent/i);
  expect(screen.queryByText('Missed appointments')).not.toBeInTheDocument();
  expect(await screen.findByText('18:30 · Wound check')).toBeInTheDocument();
  expect(getFollowUp(followUp.id).status).toBe('Missed'); // still counted as missed
});

test('an error message changes with the language (it is not left in English)', async () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: /report an emergency/i }));
  fireEvent.click(screen.getByRole('button', { name: /send the report to the doctor/i }));
  expect(await screen.findByRole('status')).toHaveTextContent('Choose the type of emergency.');
  fireEvent.click(screen.getByRole('button', { name: 'DE' }));
  expect(screen.getByRole('status')).toHaveTextContent('Wählen Sie die Art des Notfalls.');
});

test('the follow-up the doctor planned at the visit is shown big as "Your next visit", in the guest\'s language', () => {
  localStorage.setItem('clinic-follow-ups', JSON.stringify([])); // only this follow-up
  addFollowUp({ patientId: 1, date: inDays(2), time: '10:30', reason: 'Check the blisters', source: 'ENCOUNTER' });
  addFollowUp({ patientId: 1, date: inDays(5), time: '09:00', reason: 'Later one', source: 'STAFF' });
  renderPortal();
  const next = screen.getByRole('region', { name: 'Your next visit' });
  expect(next).toHaveTextContent('Check the blisters');
  expect(next).toHaveTextContent(`${dayName(inDays(2))} · 10:30`);
  expect(next).toHaveTextContent(/Your doctor planned this follow-up/);
  expect(next).not.toHaveTextContent('Later one');

  fireEvent.click(screen.getByRole('button', { name: 'DE' }));
  expect(screen.getByRole('region', { name: 'Ihr nächster Termin' })).toHaveTextContent(/Ihr Arzt hat diese Nachuntersuchung geplant/);
});

test('a request that is not confirmed yet is not shown as the next visit', () => {
  localStorage.setItem('clinic-follow-ups', JSON.stringify([]));
  renderPortal();
  expect(screen.queryByRole('region', { name: 'Your next visit' })).not.toBeInTheDocument();
});

test('the intake form starts with the guest\'s own details from the clinic record', async () => {
  const { intakeTranslations } = await import('../../data/intakeTranslations');
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: new RegExp(intakeTranslations.en.title) }));
  const details = screen.getByRole('region', { name: 'Full name & Nationality' });
  expect(details).toHaveTextContent('Anna Müller');
  expect(details).toHaveTextContent(/Sunrise Resort, 214/);
  expect(details).not.toHaveTextContent(/hotel check-in/);
});

/** The registration form, filled in by the guest (the hotel gave only the name and the room). */
const register = (name, details) => {
  const form = screen.getByRole('region', { name: `Register ${name} at the clinic` });
  const set = (label, value) => fireEvent.change(within(form).getByLabelText(label), { target: { value } });
  set(/Date of birth/, details.dateOfBirth);
  set(/Gender/, details.sex);
  set(/Nationality/, 'German');
  set(/^Passport/, details.passport);
  fireEvent.click(within(form).getByRole('button', { name: 'Register' }));
};

test('a family room shows everybody; choosing somebody shows no data of others and registers nobody', async () => {
  renderPortal();
  expect(screen.getByRole('region', { name: 'In this room' })).toHaveTextContent('3');
  expect(screen.getByRole('button', { name: /^Anna Müller/ })).toHaveAttribute('aria-pressed', 'true');
  const before = getPatients().length;
  fireEvent.click(screen.getByRole('button', { name: /^Lena Müller/ }));
  expect(screen.queryByText(/Ankle swelling review/)).not.toBeInTheDocument(); // Anna's appointment, not Lena's
  expect(getPatients()).toHaveLength(before);
});

test('the mother registers her daughter with the clinic, then books for her', async () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: /^Lena Müller/ }));
  fireEvent.click(screen.getByRole('button', { name: /book an appointment/i })); // needs the clinic's own details first
  register('Lena Müller', { dateOfBirth: inDays(-365 * 6), sex: 'Female', passport: 'C7654321' });
  await waitFor(() => expect(getPatients().find((p) => p.name === 'Lena Müller')).toBeTruthy());
  const lena = getPatients().find((p) => p.name === 'Lena Müller');
  expect(lena).toEqual(expect.objectContaining({ patientType: 'Guest', guardianPatientId: 1, passport: 'C7654321' }));
  expect(getPatients().find((p) => p.name === 'Markus Müller')).toBeUndefined(); // the father has not used the clinic

  if (!screen.queryByLabelText('Reason')) fireEvent.click(await screen.findByRole('button', { name: /book an appointment/i }));
  fireEvent.click(await screen.findByRole('button', { name: dayName(inDays(4)) }));
  fireEvent.click(screen.getByRole('button', { name: '10:00' }));
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'Ear ache' } });
  fireEvent.click(screen.getByRole('button', { name: /send request/i }));
  await waitFor(() => expect(getFollowUpsForPatient(lena.id)).toEqual([expect.objectContaining({ reason: 'Ear ache' })]));

  fireEvent.click(await screen.findByRole('button', { name: /intake|health form/i }));
  expect(screen.getByText('Filled in by Anna Müller for Lena Müller.')).toBeInTheDocument();
});

test('an emergency can be reported for somebody who is not registered', async () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: /^Markus Müller/ }));
  fireEvent.click(screen.getByRole('button', { name: /report an emergency/i }));
  fireEvent.change(screen.getByLabelText('Emergency type'), { target: { value: 'Chest pain' } });
  fireEvent.change(screen.getByLabelText('Location'), { target: { value: 'Beach' } });
  fireEvent.click(screen.getByRole('button', { name: /send the report to the doctor/i }));
  expect(await screen.findByRole('status')).toHaveTextContent(/sent to the doctor/i);
  fireEvent.click(screen.getByRole('button', { name: 'Back' }));
  expect(screen.getByRole('region', { name: 'My emergency reports' })).toHaveTextContent('Chest pain'); // he sees the doctor's answer here
});

test('prescriptions have their own screen', () => {
  renderPortal('/portal/prescriptions');
  expect(screen.getByRole('heading', { name: 'My Prescriptions' })).toBeInTheDocument();
});

test('the patient cancels an own appointment after a question', async () => {
  const booked = addFollowUp({ patientId: 1, date: inDays(6), time: '18:00', reason: 'Not needed any more' }).followUp;
  const ask = jest.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValue(true);
  renderPortal();
  const row = screen.getByText('18:00 · Not needed any more').closest('li');
  fireEvent.click(within(row).getByRole('button', { name: /^Cancel visit/ }));
  expect(getFollowUp(booked.id).status).toBe('Upcoming');
  fireEvent.click(within(row).getByRole('button', { name: /^Cancel visit/ }));
  expect(await screen.findByText('Your visit is cancelled.')).toBeInTheDocument();
  expect(getFollowUp(booked.id)).toEqual(expect.objectContaining({ status: 'Cancelled', cancelledBy: 'PATIENT' }));
  expect(within(row).getByText('Cancelled')).toBeInTheDocument();
  expect(within(row).queryByRole('button')).not.toBeInTheDocument();
  ask.mockRestore();
});
