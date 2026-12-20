import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Dashboard from './Dashboard';
import { login } from '../../utils/auth';
import { addFollowUp, requestAppointment } from '../../utils/followUpStore';
import { addEmergencyAlert } from '../../utils/emergencyStorage';
import { dispense } from '../../utils/medicationStore';

const inDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return d.toISOString().slice(0, 10);
};

function renderDashboard() {
  return render(
    <MemoryRouter>
      <Dashboard />
    </MemoryRouter>
  );
}

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
});

test('shows overdue follow-ups from the shared follow-up list', async () => {
  await login('doctor', '1234', 'doctor');
  addFollowUp({ patientId: 5, date: inDays(-3), time: '09:00', reason: 'Missed wound check' });
  renderDashboard();
  expect(screen.getByText(/Missed wound check/)).toBeInTheDocument();
  expect(screen.getByText('Overdue', { selector: '.badge' })).toBeInTheDocument();
});

test('the nurse sees pending appointment requests from the patient portal', async () => {
  await login('nurse', '1234', 'nurse');
  requestAppointment({ patientId: 1, date: inDays(4), time: '10:30', reason: 'Booked online' });
  renderDashboard();
  expect(screen.getByText('Appointment requests')).toBeInTheDocument();
  expect(screen.getByText(/Booked online/)).toBeInTheDocument();
});

test('the doctor does not get the nurse-only requests panel', async () => {
  await login('doctor', '1234', 'doctor');
  renderDashboard();
  expect(screen.queryByText('Appointment requests')).not.toBeInTheDocument();
});

test('medication alerts come from the same inventory as the Medications page', async () => {
  await login('doctor', '1234', 'doctor');
  dispense(3, 50); // Amoxicillin 60 -> 10, below the minimum of 25
  renderDashboard();
  expect(screen.getByText('Amoxicillin 500mg')).toBeInTheDocument();
});

test('active emergencies are counted', async () => {
  await login('doctor', '1234', 'doctor');
  addEmergencyAlert({ type: 'Heat stroke', location: 'Tennis court', reporterRole: 'nurse' });
  renderDashboard();
  expect(screen.getByText('Heat stroke')).toBeInTheDocument();
});
