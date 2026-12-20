import { render, screen, fireEvent, within } from '@testing-library/react';
import RoomWalkIn from './RoomWalkIn';
import { login } from '../../utils/auth';
import { getPatient, getPatients } from '../../utils/patientStore';
import { listStays } from '../../utils/stayStore';

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
});

test('the nurse finds the people of a room and registers only the one who walked in', async () => {
  const onRegistered = jest.fn();
  render(<RoomWalkIn onRegistered={onRegistered} />);
  fireEvent.change(screen.getByLabelText('Room of the walk-in'), { target: { value: 'sr 214' } });
  fireEvent.click(screen.getByRole('button', { name: 'Find guests' }));

  const list = await screen.findByRole('list', { name: 'Guests in room SR-214' });
  expect(within(list).getAllByRole('listitem')).toHaveLength(3);
  expect(within(list).getByRole('button', { name: 'Open the record of Anna Müller' })).toBeInTheDocument();

  const before = getPatients().length;
  fireEvent.click(within(list).getByRole('button', { name: 'Register Markus Müller' }));
  expect(await within(list).findByRole('button', { name: 'Open the record of Markus Müller' })).toBeInTheDocument();
  expect(getPatients()).toHaveLength(before + 1);
  const id = onRegistered.mock.calls[0][0];
  expect(getPatient(id)).toEqual(expect.objectContaining({ name: 'Markus Müller', placeOfStay: 'Sunrise Resort', room: '214' }));
  expect((await listStays('current')).map((s) => s.guestName).sort()).toEqual(['Anna Müller', 'Markus Müller']); // not Lena
});

test('an empty or unknown room is explained', async () => {
  render(<RoomWalkIn onRegistered={() => {}} />);
  fireEvent.change(screen.getByLabelText('Room of the walk-in'), { target: { value: 'CB-108' } });
  fireEvent.click(screen.getByRole('button', { name: 'Find guests' }));
  expect(await screen.findByRole('alert')).toBeInTheDocument();
});
