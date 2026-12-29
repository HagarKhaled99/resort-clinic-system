import { localISO } from '../../utils/dates';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Routes, Route, useLocation } from 'react-router-dom';
import Patients, { missingPatientFields } from './Patients';
import { login } from '../../utils/auth';
import { getPatients, savePatient } from '../../utils/patientStore';
import { addEncounter } from '../../utils/encounterStore';
import { isValidPhone } from './formOptions';

function IntakeTarget() {
  return <p data-testid="intake-target">{useLocation().search}</p>;
}

function renderPage(entry = '/patients') {
  return render(
    <MemoryRouter initialEntries={[entry]}>
      <Patients />
    </MemoryRouter>
  );
}

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
});

// The patient details form is opened with /patients?new=1 (the "Register patient details" link of the intake form)
function openNewPatientForm(container, { name, dob, phone }) {
  fireEvent.change(container.querySelector('input[name="name"]'), { target: { value: name } });
  fireEvent.change(container.querySelector('input[name="dateOfBirth"]'), { target: { value: dob } });
  fireEvent.change(container.querySelector('input[name="nationality"]'), { target: { value: 'Egyptian' } });
  fireEvent.change(container.querySelector('input[name="passport"]'), { target: { value: 'A12345678' } });
  fireEvent.change(container.querySelector('select[name="gender"]'), { target: { value: 'Female' } });
  fireEvent.change(container.querySelector('input[name="room"]'), { target: { value: '501' } });
  fireEvent.change(screen.getByLabelText('Telephone - number'), { target: { value: phone } });
}

test('there is no age input: the age is calculated from the date of birth (TA comment 3)', () => {
  const { container } = renderPage('/patients?new=1');
  expect(container.querySelector('[name="age"]')).toBeNull();
  const dob = new Date();
  dob.setFullYear(dob.getFullYear() - 40);
  dob.setDate(dob.getDate() - 1);
  fireEvent.change(container.querySelector('input[name="dateOfBirth"]'), { target: { value: localISO(dob) } });
  expect(screen.getByLabelText('Calculated age')).toHaveTextContent('40 (calculated)');
});

test('a date of birth in the future is refused', () => {
  const { container } = renderPage('/patients?new=1');
  openNewPatientForm(container, { name: 'Baby Test', dob: '2099-01-01', phone: '1001234567' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(screen.getByRole('alert')).toHaveTextContent(/cannot be in the future/i);
});

test('the phone number must match the country code', () => {
  const { container } = renderPage('/patients?new=1');
  openNewPatientForm(container, { name: 'Omar Test', dob: '1990-05-05', phone: '12345' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(screen.getByRole('alert')).toHaveTextContent(/does not match \+20/);
  expect(isValidPhone('+20', '1001234567')).toBe(true);
  expect(isValidPhone('+48', '501234567')).toBe(true);
});

test('a new patient is saved in the shared store and shows the calculated age', async () => {
  const { container, unmount } = renderPage('/patients?new=1');
  openNewPatientForm(container, { name: 'Omar Test', dob: '1990-05-05', phone: '1001234567' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  await waitFor(() => expect(getPatients().some((p) => p.name === 'Omar Test' && p.age === undefined)).toBe(true));
  unmount();

  // Back on Patient Records later: the new patient is in the list with the age calculated
  renderPage();
  fireEvent.click(screen.getAllByText('Omar Test')[0]);
  expect(screen.getByRole('heading', { name: 'Omar Test' })).toBeInTheDocument();
  expect(screen.getByText(/^\d+ years$/)).toBeInTheDocument();
});

test('the record shows the visit history from the encounter store', () => {
  addEncounter({ patientId: 1, complaint: 'Ear pain', classification: 'Other', diagnosis: 'Otitis externa' });
  renderPage(); // Anna Müller is selected first
  expect(screen.getByText('Otitis externa')).toBeInTheDocument();
});

test('the record shows whether it is connected with a login; the clinic neither checks in nor sees stay dates', async () => {
  renderPage();
  fireEvent.click(screen.getByRole('button', { name: /Anna Müller/ }));
  const access = await screen.findByRole('region', { name: 'Portal access' });
  await waitFor(() => expect(access).toHaveTextContent('Connected with room login SR-214'));
  expect(screen.queryByRole('button', { name: /check in|check out/i })).not.toBeInTheDocument();
});

test('a returning patient is connected with their room only by the staff, after the passport check', async () => {
  window.confirm = jest.fn(() => true);
  savePatient({ id: 50, name: 'Markus Müller', patientType: 'Guest', phone: '+49 15122334455', nationality: 'German', dateOfBirth: '1984-01-01' });
  renderPage('/patients?patient=50');
  const access = await screen.findByRole('region', { name: 'Portal access' });
  expect(await within(access).findByText(/Not connected with a room login/)).toBeInTheDocument(); // same name + room: still not joined
  fireEvent.change(within(access).getByLabelText('Room to connect'), { target: { value: 'SR-214' } });
  fireEvent.click(within(access).getByRole('button', { name: 'Find' }));
  fireEvent.click(await within(access).findByRole('button', { name: 'Connect with Markus Müller' }));
  expect(await within(access).findByText(/Connected\. The nurse gives the patient a PIN code/)).toBeInTheDocument();
  expect(window.confirm).toHaveBeenCalledWith(expect.stringMatching(/passport/));
});

test('a walk-in: name and room are filled in, the patient gives the rest, then the record is connected', async () => {
  const { container } = renderPage();
  fireEvent.change(screen.getByLabelText('Room of the walk-in'), { target: { value: 'SR-214' } });
  fireEvent.click(screen.getByRole('button', { name: 'Find guests' }));
  fireEvent.click(await screen.findByRole('button', { name: 'Register Markus Müller' }));
  const field = (name) => container.querySelector(`[name="${name}"]`);
  expect(field('name')).toHaveValue('Markus Müller');
  expect(field('placeOfStay')).toHaveValue('Sunrise Resort');
  expect(field('room')).toHaveValue('214');
  expect(field('dateOfBirth')).toHaveValue(''); // the hotel does not give it
  expect(screen.getByLabelText('Telephone - number')).toHaveValue('');

  openNewPatientForm(container, { name: 'Markus Müller', dob: '1984-01-01', phone: '1001234567' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  await waitFor(() => expect(getPatients().some((p) => p.name === 'Markus Müller')).toBe(true));
  const saved = getPatients().find((p) => p.name === 'Markus Müller');
  await waitFor(() => expect(JSON.parse(localStorage.getItem('clinicPatientStays'))).toContainEqual(expect.objectContaining({ patientId: saved.id })));
});

test('saving a new patient goes straight to the intake form of that patient', async () => {
  const { container } = render(
    <MemoryRouter initialEntries={['/patients?new=1']}>
      <Routes>
        <Route path="/patients" element={<Patients />} />
        <Route path="/patient-intake" element={<IntakeTarget />} />
      </Routes>
    </MemoryRouter>
  );
  openNewPatientForm(container, { name: 'Lina Test', dob: '1990-05-05', phone: '1001234567' });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  const target = await screen.findByTestId('intake-target');
  const saved = getPatients().find((p) => p.name === 'Lina Test');
  expect(target).toHaveTextContent(`?patient=${saved.id}&mode=print&new=1`);
});

test('the New patient button opens the intake form (print it blank or register the patient)', () => {
  render(
    <MemoryRouter initialEntries={['/patients']}>
      <Routes>
        <Route path="/patients" element={<Patients />} />
        <Route path="/patient-intake" element={<IntakeTarget />} />
      </Routes>
    </MemoryRouter>
  );
  fireEvent.click(screen.getByRole('button', { name: /new patient/i }));
  expect(screen.getByTestId('intake-target')).toHaveTextContent('?mode=print&new=1');
});

test('mandatory fields are marked with * and listed when missing; optional ones may stay empty', async () => {
  const { container } = renderPage('/patients?new=1');
  expect(screen.getByText(/Fields with/)).toHaveTextContent('Fields with * must be filled; everything else is optional.');
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(screen.getByRole('alert')).toHaveTextContent('Please fill in: Full name, Date of birth, Gender, Nationality, Passport / ID.');
  expect(container.querySelector('input[name="name"]')).toHaveAttribute('aria-invalid', 'true');
  expect(container.querySelector('input[name="passport"]')).toBeRequired(); // required since Dec 2026 (V21)
  expect(container.querySelector('input[name="passport"]')).toHaveAttribute('aria-invalid', 'true');

  // a place of stay needs a room; a "Yes" needs its details
  openNewPatientForm(container, { name: 'Lina Test', dob: '1990-05-05', phone: '' });
  fireEvent.change(container.querySelector('input[name="room"]'), { target: { value: '' } });
  fireEvent.change(container.querySelector('input[name="placeOfStay"]'), { target: { value: 'Sunrise Resort' } });
  fireEvent.click(within(screen.getByRole('radiogroup', { name: 'Allergic to any medicine?' })).getByLabelText('Yes'));
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(screen.getByRole('alert')).toHaveTextContent('Please fill in: Room number, Medicine allergy – specify.');
});

test('missingPatientFields: only identity, the room of a place of stay and the details of a Yes', () => {
  const ok = { name: 'A B', dateOfBirth: '1990-01-01', gender: 'Male', nationality: 'German', passport: 'C01X00T47', patientType: 'Guest', placeOfStay: '', room: '' };
  expect(missingPatientFields(ok)).toEqual([]); // phone, address, stay dates … are optional
  expect(missingPatientFields({ ...ok, insurance: true, insuranceDetails: ' ' })).toEqual(['Insurance – specify']);
});

test('a non-guest needs a stay place name or an address, but no room', () => {
  const base = { name: 'Karim Saleh', dateOfBirth: '1985-03-02', gender: 'Male', nationality: 'Egyptian', passport: '29801011234567', patientType: 'Non-guest' };
  expect(missingPatientFields(base)).toEqual(['Stay place name or current address']);
  expect(missingPatientFields({ ...base, placeOfStay: 'Blue Lagoon Apartments' })).toEqual([]); // no room number needed
  expect(missingPatientFields({ ...base, address: 'El Kawther, Hurghada' })).toEqual([]);
  expect(missingPatientFields({ ...base, gender: '' })).toContain('Gender');
});

test('still here / left comes from the departure day the patient told the clinic, and the clinic edits its own record', async () => {
  savePatient({ ...getPatients().find((p) => p.id === 1), departureDate: localISO() });
  savePatient({ ...getPatients().find((p) => p.id === 2), departureDate: '2020-01-01' });
  const { container } = renderPage('/patients?patient=1');
  const list = container.querySelector('.pt-list');
  fireEvent.click(screen.getByRole('button', { name: 'Still here' }));
  expect(within(list).getByText('Anna Müller')).toBeInTheDocument();
  expect(within(list).queryByText('Ivan Petrov')).not.toBeInTheDocument();
  fireEvent.click(screen.getAllByRole('button', { name: 'Left' })[0]);
  expect(within(list).getByText('Ivan Petrov')).toBeInTheDocument();
  expect(within(list).queryByText('Anna Müller')).not.toBeInTheDocument();

  fireEvent.click(screen.getByRole('button', { name: 'All' }));
  fireEvent.click(screen.getByRole('button', { name: 'Edit' }));
  expect(container.querySelector('input[name="departureDate"]')).not.toHaveAttribute('readonly');
  expect(container.querySelector('input[name="email"]')).toBeInTheDocument();
});

test('a patient added by mistake is hidden with a reason and can be brought back', async () => {
  const wrong = savePatient({ name: 'Mistake Person', room: '777', nationality: 'Italian', gender: 'Male', dateOfBirth: '1990-01-01' });
  renderPage(`/patients?patient=${wrong.id}`);
  fireEvent.click(screen.getByRole('button', { name: 'Added by mistake' }));
  expect(screen.getByRole('button', { name: 'Hide record' })).toBeDisabled(); // the reason is needed
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'Entered twice' } });
  fireEvent.click(screen.getByRole('button', { name: 'Hide record' }));
  const back = await screen.findByRole('button', { name: 'Bring back Mistake Person' });
  expect(getPatients().some((p) => p.id === wrong.id)).toBe(false);
  expect(screen.getByText('Entered twice')).toBeInTheDocument();
  fireEvent.click(back);
  await waitFor(() => expect(screen.queryByRole('button', { name: 'Bring back Mistake Person' })).not.toBeInTheDocument());
  expect(getPatients().some((p) => p.id === wrong.id)).toBe(true);
});

test('a patient with a visit cannot be hidden, and only the doctor prints the report', async () => {
  const seen = savePatient({ name: 'Seen Person', room: '778', nationality: 'Italian', gender: 'Male', dateOfBirth: '1990-01-01' });
  addEncounter({ patientId: seen.id, complaint: 'Cough', diagnosis: '', classification: 'Other' });
  const { unmount } = renderPage(`/patients?patient=${seen.id}`);
  expect(screen.queryByRole('button', { name: 'Added by mistake' })).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /Print report/ })).not.toBeInTheDocument();
  unmount();
  await login('doctor', '1234', 'doctor');
  renderPage(`/patients?patient=${seen.id}`);
  expect(screen.getByRole('button', { name: /Print report/ })).toBeInTheDocument();
});

test.each([
  ['name', '12345', /written with letters/],
  ['dateOfBirth', '1700-05-01', /nobody is older than 120 years/],
  ['email', 'ola@example', /check the e-mail/],
  ['arrivalDate', '1700-01-01', /arrival date cannot be before the date of birth/],
  ['departureDate', '2199-01-01', /check the departure date/],
  ['passport', '-----', /5 to 20 letters or digits/],
])('a wrong %s (%s) is refused and nothing is saved', (field, typed, message) => {
  const { container } = renderPage('/patients?new=1');
  const before = getPatients().length;
  openNewPatientForm(container, { name: 'Omar Test', dob: '1990-05-05', phone: '1001234567' });
  fireEvent.change(container.querySelector(`input[name="${field}"]`), { target: { value: typed } });
  fireEvent.click(screen.getByRole('button', { name: 'Save patient' }));
  expect(screen.getByRole('alert')).toHaveTextContent(message);
  expect(getPatients()).toHaveLength(before);
});

test('an impossible date of birth shows no age', () => {
  const { container } = renderPage('/patients?new=1');
  fireEvent.change(container.querySelector('input[name="dateOfBirth"]'), { target: { value: '1700-05-01' } });
  expect(screen.getByLabelText('Calculated age')).toHaveTextContent('Please check the date');
});
