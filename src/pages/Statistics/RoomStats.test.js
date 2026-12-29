import { fireEvent, render, screen } from '@testing-library/react';
import RoomStats from './RoomStats';

jest.mock('../../utils/roomStatsStore', () => ({
  useRoomStats: () => [
    { room: 'SR-214', hotel: 'Sunrise Resort', clinicPatients: 1, visits: 2, emergencies: 0, appointments: 1, missed: 0 },
    { room: 'CB-101', hotel: 'Coral Bay Hotel', clinicPatients: 1, visits: 0, emergencies: 0, appointments: 0, missed: 0 },
  ],
}));

test('patients and their use of the clinic per room – no hotel guest counts', () => {
  render(<RoomStats month="2026-12" />);
  expect(screen.getByText('SR-214')).toBeInTheDocument();
  expect(screen.queryByRole('columnheader', { name: 'Guests' })).not.toBeInTheDocument();
  expect(screen.getByRole('columnheader', { name: 'Patients' })).toBeInTheDocument();
  // the total row: its first cell covers room and hotel, so every sum is under its own column
  const total = screen.getByText('All rooms').closest('tr');
  expect(total.cells[0].colSpan).toBe(2);
  expect([...total.cells].slice(1).map((c) => c.textContent)).toEqual(['2', '2', '0', '1', '0']);
  fireEvent.change(screen.getByLabelText('Find a room'), { target: { value: 'cb' } });
  expect(screen.queryByText('SR-214')).not.toBeInTheDocument();
  expect(screen.getByText('CB-101')).toBeInTheDocument();
});

test('the hotel sees neither appointments nor missed ones', () => {
  render(<RoomStats month="2026-12" appointments={false} />);
  expect(screen.getAllByRole('columnheader').map((h) => h.textContent)).toEqual(['Room', 'Hotel', 'Patients', 'Visits', 'Emergencies']);
  expect(screen.queryByText(/appointment/i)).not.toBeInTheDocument();
});
