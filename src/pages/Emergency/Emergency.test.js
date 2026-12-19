import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import Emergency from './Emergency';
import { login } from '../../utils/auth';
import { addEmergencyAlert } from '../../utils/emergencyStorage';

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
});

const PHOTO = 'data:image/png;base64,iVBORw0KGgo='; // a photo of the incident (patients and guests must add one)

/** Patients and guests: take/choose a photo and wait until it is shown. */
async function addPhoto() {
  fireEvent.change(screen.getByLabelText('Photo of the incident'),
    { target: { files: [new File(['photo'], 'incident.png', { type: 'image/png' })] } });
  await waitFor(() => expect(screen.getByRole('img', { name: 'The incident' })).toBeInTheDocument());
}

async function sendReport(type, location) {
  if (screen.queryByLabelText('Photo of the incident')) await addPhoto();
  fireEvent.change(screen.getByLabelText('Emergency type'), { target: { value: type } });
  fireEvent.change(screen.getByLabelText('Location'), { target: { value: location } });
  fireEvent.click(screen.getByRole('button', { name: /send alert/i }));
  await waitFor(() => expect(screen.getByRole('status')).toBeInTheDocument());
}

test('location is mandatory', async () => {
  await login('nurse', '1234', 'nurse');
  render(<Emergency />);
  fireEvent.change(screen.getByLabelText('Emergency type'), { target: { value: 'Fall / injury' } });
  fireEvent.click(screen.getByRole('button', { name: /send alert/i }));
  await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent(/enter the location/i));
});

test('a nurse report appears in the list with status Sent', async () => {
  await login('nurse', '1234', 'nurse');
  render(<Emergency />);
  await sendReport('Heat stroke', 'Beach bar');
  expect(screen.getByText('Location: Beach bar')).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /update to/i })).not.toBeInTheDocument(); // nurse cannot move it
});

test('only the doctor moves the alert forward – and the doctor only receives, he has no send form', async () => {
  addEmergencyAlert({ type: 'Chest pain', location: 'Lobby', reportedBy: 'Nurse Mona Ali', reporterRole: 'nurse' });
  await login('doctor', '1234', 'doctor');
  render(<Emergency />);
  expect(screen.queryByRole('button', { name: /send alert/i })).not.toBeInTheDocument();
  fireEvent.click(screen.getAllByRole('button', { name: 'Update to Acknowledged' })[0]);
  await waitFor(() => expect(screen.getAllByText('Acknowledged').length).toBeGreaterThan(0));
});

test('a patient report is marked and the patient sees only their own reports', async () => {
  addEmergencyAlert({ type: 'Chest pain', location: 'Lobby', reportedBy: 'Nurse Mona Ali', reporterRole: 'nurse' });
  // an earlier guest of the same room (another patient) – must not be visible
  addEmergencyAlert({ type: 'Fall / injury', location: 'Old guest room', reporterRole: 'patient', reporterPatientId: 99, photo: PHOTO });
  // logged-in patient Anna Müller (patient 1)
  sessionStorage.setItem('resortClinicUser', JSON.stringify({ username: 'sr-214', name: 'Anna Müller', role: 'patient', patientId: 1 }));
  render(<Emergency />);
  expect(screen.queryByText('Location: Lobby')).not.toBeInTheDocument();
  expect(screen.queryByText('Location: Old guest room')).not.toBeInTheDocument();

  await sendReport('Allergic reaction', 'Sunrise Resort room 214');
  expect(screen.getByRole('status')).toHaveTextContent(/sent to the nurse on duty/i);
  expect(screen.getByText(/the nurse on duty is checking your report/i)).toBeInTheDocument();
});

const waitingPatientReport = () => addEmergencyAlert({
  type: 'Sunburn', location: 'Sunrise Resort room 214', reportedBy: 'Anna Müller', reporterRole: 'patient', reporterPatientId: 1, photo: PHOTO,
});

test('the doctor does not see a patient report before the nurse approves it', async () => {
  waitingPatientReport();
  await login('doctor', '1234', 'doctor');
  render(<Emergency />);
  expect(screen.queryByText('Sunburn')).not.toBeInTheDocument();
});

test('the nurse approves a patient report and it goes to the doctor', async () => {
  waitingPatientReport();
  await login('nurse', '1234', 'nurse');
  const { unmount } = render(<Emergency />);
  fireEvent.click(screen.getByRole('button', { name: /approve – send to the doctor/i }));
  expect(await screen.findByText('No patient reports waiting for you.')).toBeInTheDocument();
  unmount();

  sessionStorage.clear();
  await login('doctor', '1234', 'doctor');
  render(<Emergency />);
  expect(screen.getByText('Sunburn')).toBeInTheDocument();
});

test('the nurse declines with advice and the patient reads it', async () => {
  waitingPatientReport();
  await login('nurse', '1234', 'nurse');
  const { unmount } = render(<Emergency />);
  fireEvent.click(screen.getByRole('button', { name: /not an emergency – give advice/i }));
  fireEvent.click(screen.getByRole('button', { name: /send advice to the patient/i }));
  expect(await screen.findByRole('alert')).toHaveTextContent(/write what the patient should do/i);
  fireEvent.change(screen.getByLabelText('Advice for the patient'), { target: { value: 'Use after-sun cream and come at 10:00.' } });
  fireEvent.click(screen.getByRole('button', { name: /send advice to the patient/i }));
  expect(await screen.findByText('No patient reports waiting for you.')).toBeInTheDocument();
  unmount();

  sessionStorage.setItem('resortClinicUser', JSON.stringify({ username: 'sr-214', name: 'Anna Müller', role: 'patient', patientId: 1 }));
  render(<Emergency />);
  expect(screen.getByText('Use after-sun cream and come at 10:00.')).toBeInTheDocument();
  expect(screen.getByText('Answered by the nurse')).toBeInTheDocument();
});

test('a patient cannot send a report without a photo; the nurse sees the photo', async () => {
  sessionStorage.setItem('resortClinicUser', JSON.stringify({ username: 'sr-214', name: 'Anna Müller', role: 'patient', patientId: 1 }));
  const { unmount } = render(<Emergency />);
  fireEvent.change(screen.getByLabelText('Emergency type'), { target: { value: 'Fall / injury' } });
  fireEvent.change(screen.getByLabelText('Location'), { target: { value: 'Sunrise Resort room 214' } });
  fireEvent.click(screen.getByRole('button', { name: /send alert/i }));
  await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent(/photo of the incident/i));

  await addPhoto();
  fireEvent.click(screen.getByRole('button', { name: /send alert/i }));
  await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent(/sent to the nurse on duty/i));
  unmount();

  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
  render(<Emergency />);
  // shown in her review card and in the list of all reports
  expect(screen.getAllByRole('img', { name: 'The incident' })[0]).toHaveAttribute('src', expect.stringMatching(/^data:image\//));
});
