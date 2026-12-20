import { render, screen, fireEvent } from '@testing-library/react';
import PatientPortal from './PatientPortal';
import { login } from '../../utils/auth';
import { addFollowUp, markMissed, getFollowUp } from '../../utils/followUpStore';

const inDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return d.toISOString().slice(0, 10);
};

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('SR-214', '1234', 'patient'); // room SR-214: Anna Müller, patient 1
});

test('the patient sees only their own appointments', () => {
  addFollowUp({ patientId: 2, date: inDays(3), time: '15:00', reason: 'Someone else' });
  render(<PatientPortal />);
  expect(screen.getByText('Hello, Anna')).toBeInTheDocument();
  expect(screen.getByText(/Sunrise Resort/)).toBeInTheDocument(); // room SR-214 · Sunrise Resort
  expect(screen.getByText(/Ankle swelling review/)).toBeInTheDocument(); // Anna's demo follow-up
  expect(screen.queryByText('Someone else')).not.toBeInTheDocument();
});

const dayName = (iso) => new Date(`${iso}T12:00:00`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' });

test('booking opens its own screen and the request appears in "Your appointments"', () => {
  render(<PatientPortal />);
  fireEvent.click(screen.getByRole('button', { name: /book an appointment/i }));
  expect(screen.getByRole('heading', { name: 'Book an appointment' })).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: dayName(inDays(4)) }));
  fireEvent.click(screen.getByRole('button', { name: '10:00' }));
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'Sunburn on shoulders' } });
  fireEvent.click(screen.getByRole('button', { name: /send request/i }));

  // back on the home screen
  expect(screen.getByRole('status')).toHaveTextContent(/request sent .* at 10:00/i);
  expect(screen.getByText('10:00 · Sunburn on shoulders')).toBeInTheDocument();
  expect(screen.getByText('Waiting for the nurse to confirm')).toBeInTheDocument();
});

test('the back arrow returns to the home screen', () => {
  render(<PatientPortal />);
  fireEvent.click(screen.getByRole('button', { name: /book an appointment/i }));
  fireEvent.click(screen.getByRole('button', { name: 'Back' }));
  expect(screen.getByText('Your appointments')).toBeInTheDocument();
});

test('the emergency form is one click away and asks for a photo', () => {
  render(<PatientPortal />);
  fireEvent.click(screen.getByRole('button', { name: /report an emergency/i }));
  expect(screen.getByLabelText('Emergency type')).toBeInTheDocument();
  expect(screen.getByLabelText('Photo of the incident')).toBeInTheDocument();
  expect(screen.getByLabelText('Phone number')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: /send to the nurse/i })).toBeInTheDocument();
});

test('the patient can change the language of the portal', () => {
  render(<PatientPortal />);
  fireEvent.click(screen.getByRole('button', { name: 'DE' }));
  expect(screen.getByText('Hallo, Anna')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: /termin buchen/i })).toBeInTheDocument();
  expect(localStorage.getItem('resortClinicLanguage')).toBe('de'); // remembered, also for the login page

  fireEvent.click(screen.getByRole('button', { name: 'ع' }));
  expect(screen.getByText('مواعيدك').closest('.portal')).toHaveAttribute('dir', 'rtl');
});

test('a missed appointment can be booked again from the portal', () => {
  const { followUp } = addFollowUp({ patientId: 1, date: inDays(-2), time: '11:30', reason: 'Wound check' });
  markMissed(followUp.id);
  render(<PatientPortal />);
  expect(screen.getByText('Missed appointments')).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Book again' }));
  expect(screen.getByText('Booking again: Wound check')).toBeInTheDocument();
  expect(screen.queryByLabelText('Reason')).not.toBeInTheDocument(); // same reason as before
  fireEvent.click(screen.getByRole('button', { name: dayName(inDays(3)) }));
  fireEvent.click(screen.getByRole('button', { name: '14:00' }));
  fireEvent.click(screen.getByRole('button', { name: /send request/i }));

  expect(screen.getByRole('status')).toHaveTextContent(/request sent/i);
  expect(screen.queryByText('Missed appointments')).not.toBeInTheDocument();
  expect(screen.getByText('14:00 · Wound check')).toBeInTheDocument();
  expect(getFollowUp(followUp.id).status).toBe('Missed'); // still counted as missed
});

test('an error message changes with the language (it is not left in English)', async () => {
  render(<PatientPortal />);
  fireEvent.click(screen.getByRole('button', { name: /report an emergency/i }));
  fireEvent.click(screen.getByRole('button', { name: /send to the nurse/i }));
  expect(await screen.findByRole('status')).toHaveTextContent('Choose the type of emergency.');
  fireEvent.click(screen.getByRole('button', { name: 'DE' }));
  expect(screen.getByRole('status')).toHaveTextContent('Wählen Sie die Art des Notfalls.');
});
