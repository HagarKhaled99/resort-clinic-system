import { localISO } from '../../utils/dates';
import { render, screen, fireEvent } from '@testing-library/react';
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

test('the patient can change the language of the portal', () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: 'DE' }));
  expect(screen.getByText('Hallo, Anna')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: /termin buchen/i })).toBeInTheDocument();
  expect(localStorage.getItem('resortClinicLanguage')).toBe('de'); // remembered, also for the login page

  fireEvent.click(screen.getByRole('button', { name: 'ع' }));
  expect(screen.getByText('مواعيدك').closest('.portal')).toHaveAttribute('dir', 'rtl');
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

test('the intake form starts with the guest\'s own details from the hotel check-in', async () => {
  const { intakeTranslations } = await import('../../data/intakeTranslations');
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: new RegExp(intakeTranslations.en.title) }));
  const details = screen.getByRole('region', { name: 'Full name & Nationality' });
  expect(details).toHaveTextContent('Anna Müller');
  expect(details).toHaveTextContent(/Sunrise Resort, 214/);
  expect(details).toHaveTextContent(/from the hotel check-in/);
});

test('the intake form of a child says who filled it in', () => {
  renderPortal();
  fireEvent.click(screen.getByRole('button', { name: /^Lena Müller/ }));
  fireEvent.click(screen.getByRole('button', { name: /intake|health form/i }));
  expect(screen.getByText('Filled in by Anna Müller for Lena Müller.')).toBeInTheDocument();
});
