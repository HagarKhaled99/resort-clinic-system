import { render, screen } from '@testing-library/react';
import RoomStats from './RoomStats';

jest.mock('../../utils/roomStatsStore', () => ({
  useRoomStats: () => [
    { room: 'SR-214', hotel: 'Sunrise Resort', guests: 3, clinicPatients: 1, visits: 2, emergencies: 0, appointments: 1, missed: 0 },
    { room: 'CB-101', hotel: 'Coral Bay Hotel', guests: 4, clinicPatients: 0, visits: 0, emergencies: 0, appointments: 0, missed: 0 },
  ],
}));

test('the clinic sees only rooms whose guests used the clinic, and no hotel guest counts', () => {
  render(<RoomStats month="2026-12" clinic />);
  expect(screen.getByText('SR-214')).toBeInTheDocument();
  expect(screen.queryByText('CB-101')).not.toBeInTheDocument();
  expect(screen.queryByRole('columnheader', { name: 'Guests' })).not.toBeInTheDocument();
  expect(screen.getByRole('columnheader', { name: 'Patients' })).toBeInTheDocument();
  expect(screen.queryByLabelText(/Only rooms with clinic activity/)).not.toBeInTheDocument();
});

test('the hotel still sees every room with its guests', () => {
  render(<RoomStats month="2026-12" />);
  expect(screen.getByRole('columnheader', { name: 'Guests' })).toBeInTheDocument();
  screen.getByLabelText(/Only rooms with clinic activity/).click();
  expect(screen.getByText('CB-101')).toBeInTheDocument();
});
