import { render, screen, fireEvent, within, waitFor } from '@testing-library/react';
import Medications from './Medications';
import { login } from '../../utils/auth';
import { getTotalStock } from '../../utils/medicationStore';
import { searchMedicines } from './medicineApi';

jest.mock('./medicineApi', () => ({ searchMedicines: jest.fn() }));

beforeEach(async () => {
  // CRA resets mocks before every test, so the empty search answer is set here
  searchMedicines.mockResolvedValue([]);
  localStorage.clear();
  sessionStorage.clear();
});

test('the doctor can view the stock but has no Add button', async () => {
  await login('doctor', '1234', 'doctor');
  render(<Medications />);
  expect(screen.getByText('Stock overview')).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /add medication/i })).not.toBeInTheDocument();
});

test('type is chosen with check boxes and a new medicine needs one type', async () => {
  await login('nurse', '1234', 'nurse');
  render(<Medications />);
  fireEvent.click(screen.getByRole('button', { name: /add medication/i }));

  fireEvent.change(screen.getByPlaceholderText(/paracetamol 500mg/i), { target: { value: 'Omeprazole 20mg' } });
  fireEvent.change(screen.getByPlaceholderText(/new batch number/i), { target: { value: 'OME-001' } });
  fireEvent.change(screen.getByPlaceholderText(/enter quantity/i), { target: { value: '40' } });
  fireEvent.change(screen.getByLabelText(/expiry month/i), { target: { value: '2030-01' } });
  fireEvent.click(screen.getByRole('button', { name: /save medication/i }));
  expect(await screen.findByText(/tick one medication type/i, {}, { timeout: 3000 })).toBeInTheDocument();

  fireEvent.click(screen.getByRole('checkbox', { name: 'Capsule' }));
  fireEvent.click(screen.getByRole('button', { name: /save medication/i }));
  expect(await screen.findByText(/40 units of Omeprazole 20mg/, {}, { timeout: 3000 })).toBeInTheDocument();
  expect(screen.getAllByText('OME-001').length).toBeGreaterThan(0);
});

test('existing batches of a medicine are shown as check boxes; ticking one adds to that batch', async () => {
  await login('nurse', '1234', 'nurse');
  render(<Medications />);
  const before = getTotalStock(2);
  fireEvent.click(screen.getByRole('button', { name: /add medication/i }));

  fireEvent.change(screen.getByPlaceholderText(/paracetamol 500mg/i), { target: { value: 'Ibuprofen 400mg' } });
  const batches = screen.getByRole('group', { name: 'Batch' });
  fireEvent.click(within(batches).getByRole('checkbox', { name: /IBU-004/ }));
  fireEvent.change(screen.getByPlaceholderText(/enter quantity/i), { target: { value: '12' } });
  fireEvent.click(screen.getByRole('button', { name: /save medication/i }));

  await waitFor(() => expect(getTotalStock(2)).toBe(before + 12));
});

test('filters by status', async () => {
  await login('doctor', '1234', 'doctor');
  render(<Medications />);
  fireEvent.click(screen.getByRole('button', { name: /^Expired/ }));
  expect(screen.getByText('Hydrocortisone Cream 1%')).toBeInTheDocument();
  expect(screen.queryByText('Cetirizine 10mg')).not.toBeInTheDocument();
});
