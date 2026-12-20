import { render, screen } from '@testing-library/react';
import MyVisitReports from './MyVisitReports';
import * as api from '../../utils/api';

jest.mock('../../utils/api', () => ({ apiFetch: jest.fn(), isBackendEnabled: jest.fn(() => true) }));

test('shows the confirmed diagnosis, medicines, instructions and follow-up; booking when none is planned', async () => {
  api.isBackendEnabled.mockReturnValue(true);
  api.apiFetch.mockResolvedValue([
    { id: 1, visitDateTime: '2026-12-10T10:00:00', diagnosis: 'Pharyngitis', diagnosisFinal: true, treatment: 'Rest',
      instructions: 'Drink warm fluids', prescriptions: [{ medicationName: 'Paracetamol', dose: '500 mg', frequency: '3x daily', durationDays: 3 }],
      followUpDate: '2026-12-12', followUpTime: '09:30', followUpReason: 'Throat check' },
    { id: 2, visitDateTime: '2026-12-11T10:00:00', diagnosis: null, diagnosisFinal: false, prescriptions: [] },
  ]);
  const book = jest.fn();
  render(<MyVisitReports patientId={3} onBookFollowUp={book} />);
  expect(await screen.findByText(/Pharyngitis/)).toBeInTheDocument();
  expect(screen.getByText(/Paracetamol · 500 mg · 3x daily · 3 d/)).toBeInTheDocument();
  expect(screen.getByText(/Rest. Drink warm fluids/)).toBeInTheDocument();
  expect(screen.getByText(/Throat check/)).toBeInTheDocument();
  expect(screen.getByText('The doctor has not confirmed the diagnosis yet.')).toBeInTheDocument();
  screen.getByRole('button', { name: 'Book a follow-up' }).click();
  expect(book).toHaveBeenCalled();
});
