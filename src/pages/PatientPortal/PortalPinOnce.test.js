import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import PatientPortal from './PatientPortal';
import fakeBackend from '../../utils/fakeBackend';
import { clearToken, setToken } from '../../utils/api';

const nora = { ref: 'g-7', name: 'Nora Lind', room: 'SR-121', hotel: 'Sunrise Resort', patientId: 3, registered: true, child: false, guardianPatientId: null, pinSet: true };
const record = { id: 3, fullName: 'Nora Lind', dateOfBirth: '1977-12-01', patientType: 'GUEST' };
let api;
let guests;
let mine;

const open = () => render(
  <MemoryRouter initialEntries={['/portal']}><Routes><Route path="/portal/*" element={<PatientPortal />} /></Routes></MemoryRouter>,
);
const start = (alone) => {
  api = fakeBackend({
    'GET /api/room/guests': () => guests,
    'POST /api/room/guests/g-7/identity': () => ({ token: 'id-token', expiresInMinutes: alone ? 43200 : 30, alone, patientId: 3, readablePatientIds: [3] }),
    'GET /api/patients/mine': () => mine,
    'GET /api/appointments/mine': [],
    'GET /api/emergencies/mine': [],
    'GET /api/prescriptions/mine': [],
  });
  setToken('login');
  sessionStorage.setItem('resortClinicUser', JSON.stringify({ username: 'sr-121', name: 'Nora Lind', role: 'patient', roomId: 'SR-121' }));
};
const enterPin = async () => {
  fireEvent.change(await screen.findByLabelText('Personal PIN'), { target: { value: '1234' } });
  fireEvent.click(screen.getByRole('button', { name: 'Show my information' }));
  await waitFor(() => expect(screen.queryByLabelText('Personal PIN')).not.toBeInTheDocument());
};

beforeEach(() => { localStorage.clear(); sessionStorage.clear(); guests = [nora]; mine = [record]; });
afterEach(() => { clearToken(); api.stop(); });

test('alone in the room: the PIN is asked once, not again when the portal is opened again', async () => {
  start(true);
  const first = open();
  expect(await screen.findByText(/enter your PIN once/)).toBeInTheDocument();
  await enterPin();
  first.unmount();
  open();
  await waitFor(() => expect(api.calls.filter((c) => c.path === '/api/room/guests').length).toBeGreaterThan(1));
  await screen.findAllByText(/Nora/);
  expect(screen.queryByLabelText('Personal PIN')).not.toBeInTheDocument();
});

test('a second person checked in: the PIN is asked again', async () => {
  start(true);
  const first = open();
  await enterPin();
  first.unmount();
  guests = [nora, { ...nora, ref: 'g-8', name: 'Erik Lind', patientId: null, registered: false }];
  mine = []; // the server no longer accepts the long identity
  open();
  expect(await screen.findByLabelText('Personal PIN')).toBeInTheDocument();
});

test('a shared room: opening the portal again asks for the PIN, and a new sign-in always does', async () => {
  start(false);
  const first = open();
  await enterPin();
  first.unmount();
  const second = open();
  expect(await screen.findByLabelText('Personal PIN')).toBeInTheDocument();
  second.unmount();
  sessionStorage.setItem('resortClinicIdentity', JSON.stringify({ token: 'old', patientId: 3, readable: [3], alone: true }));
  setToken('another login');
  expect(sessionStorage.getItem('resortClinicIdentity')).toBeNull();
});
