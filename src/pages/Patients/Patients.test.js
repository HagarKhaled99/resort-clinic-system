import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter, Routes, Route, useLocation } from 'react-router-dom';
import Patients from './Patients';
import { login, listRoomAccounts } from '../../utils/auth';
import { getPatients, savePatient } from '../../utils/patientStore';
import { addEncounter } from '../../utils/encounterStore';
import { isValidPhone } from './formOptions';

function IntakeTarget() {
  return <p data-testid="intake-target">{useLocation().search}</p>;
}

function renderPage() {
  return render(
    <MemoryRouter>
      <Patients />
    </MemoryRouter>
  );
}

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
});

function openNewPatientForm(container, { name, dob, phone }) {
  fireEvent.click(screen.getByRole('button', { name: /new patient/i }));
  fireEvent.change(container.querySelector('input[name="name"]'), { target: { value: name } });
  fireEvent.change(container.querySelector('input[name="dateOfBirth"]'), { target: { value: dob } });
  fireEvent.change(container.querySelector('input[name="nationality"]'), { target: { value: 'Egyptian' } });
  fireEvent.change(container.querySelector('input[name="room"]'), { target: { value: '501' } });
  fireEvent.change(screen.getByLabelText('Telephone - number'), { target: { value: phone } });
}

test('there is no age input: the age is calculated from the date of birth (TA comment 3)', () => {
  const { container } = renderPage();
  fireEvent.click(screen.getByRole('button', { name: /new patient/i }));
  expect(container.querySelector('[name="age"]')).toBeNull();
  const dob = new Date();
  dob.setFullYear(dob.getFullYear() - 40);
  dob.setDate(dob.getDate() - 1);
  fireEvent.change(container.querySelector('input[name="dateOfBirth"]'), { target: { value: dob.toISOString().slice(0, 10) } });
  expect(screen.getByLabelText('Calculated age')).toHaveTextContent('40 (calculated)');
});

test('a date of birth in the future is refused', () => {
  const { container } = renderPage();
  openNewPatientForm(container, { name: 'Baby Test', dob: '2099-01-01', phone: '1001234567' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(screen.getByRole('alert')).toHaveTextContent(/cannot be in the future/i);
});

test('the phone number must match the country code', () => {
  const { container } = renderPage();
  openNewPatientForm(container, { name: 'Omar Test', dob: '1990-05-05', phone: '12345' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(screen.getByRole('alert')).toHaveTextContent(/does not match \+20/);
  expect(isValidPhone('+20', '1001234567')).toBe(true);
  expect(isValidPhone('+48', '501234567')).toBe(true);
});

test('a new patient is saved in the shared store and shows the calculated age', async () => {
  const { container } = renderPage();
  openNewPatientForm(container, { name: 'Omar Test', dob: '1990-05-05', phone: '1001234567' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(await screen.findByRole('heading', { name: 'Omar Test' })).toBeInTheDocument();
  expect(getPatients().some((p) => p.name === 'Omar Test' && p.age === undefined)).toBe(true);
  expect(screen.getByText(/^\d+ years$/)).toBeInTheDocument();
});

test('the record shows the visit history from the encounter store', () => {
  addEncounter({ patientId: 1, complaint: 'Ear pain', classification: 'Other', diagnosis: 'Otitis externa' });
  renderPage(); // Anna Müller is selected first
  expect(screen.getByText('Otitis externa')).toBeInTheDocument();
});

test('check-in: the guest gets the room login, check-out switches it off', async () => {
  // Ivan Petrov is a guest (patient 2)
  renderPage();
  fireEvent.click(screen.getByRole('button', { name: /Ivan Petrov/ }));
  fireEvent.change(await screen.findByLabelText('Room'), { target: { value: 'CB-108' } });
  fireEvent.change(screen.getByLabelText('Guest password'), { target: { value: 'sunny-sea' } });
  fireEvent.click(screen.getByRole('button', { name: 'Check in' }));
  expect(await screen.findByText(/Checked in to CB-108/)).toBeInTheDocument();
  expect((await login('CB-108', 'sunny-sea', 'patient')).ok).toBe(true);

  window.confirm = jest.fn(() => true);
  fireEvent.click(await screen.findByRole('button', { name: 'Check out' }));
  expect(await screen.findByText(/Checked out of CB-108/)).toBeInTheDocument();
  expect((await listRoomAccounts()).find((r) => r.roomId === 'CB-108').patientId).toBeNull();
});

test('a staff patient gets a phone account instead of a room', async () => {
  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
  savePatient({ id: 3, name: 'Sara Hassan', patientType: 'Staff', phone: '+20 1001234567', nationality: 'Egyptian', room: '305' });
  renderPage();
  fireEvent.click(screen.getByRole('button', { name: /Sara Hassan/ }));
  fireEvent.click(screen.getByRole('button', { name: /create portal account/i }));
  expect(await screen.findByText(/Username: \+201001234567/)).toBeInTheDocument();
});

test('after a new patient the nurse goes on to the intake form (print or fill in)', async () => {
  const { container } = render(
    <MemoryRouter initialEntries={['/patients']}>
      <Routes>
        <Route path="/patients" element={<Patients />} />
        <Route path="/patient-intake" element={<IntakeTarget />} />
      </Routes>
    </MemoryRouter>
  );
  openNewPatientForm(container, { name: 'Lina Test', dob: '1990-05-05', phone: '1001234567' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(await screen.findByRole('status')).toHaveTextContent('Lina Test was added.');
  fireEvent.click(screen.getByRole('button', { name: /print intake form/i }));
  const saved = getPatients().find((p) => p.name === 'Lina Test');
  expect(screen.getByTestId('intake-target')).toHaveTextContent(`?patient=${saved.id}&mode=print`);
});
