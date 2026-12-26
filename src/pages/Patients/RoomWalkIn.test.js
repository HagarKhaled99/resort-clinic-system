import { render, screen, fireEvent, within } from '@testing-library/react';
import RoomWalkIn from './RoomWalkIn';
import { login } from '../../utils/auth';
import { getPatients } from '../../utils/patientStore';

beforeEach(async () => {
  localStorage.clear();
  sessionStorage.clear();
  await login('nurse', '1234', 'nurse');
});

test('the nurse finds the people of a room – only name and room – and nobody becomes a patient by looking', async () => {
  const onRegister = jest.fn();
  const onOpen = jest.fn();
  const before = getPatients().length;
  render(<RoomWalkIn onRegister={onRegister} onOpen={onOpen} />);
  const find = () => {
    fireEvent.change(screen.getByLabelText('Room of the walk-in'), { target: { value: 'sr 214' } });
    fireEvent.click(screen.getByRole('button', { name: 'Find guests' }));
    return screen.findByRole('list', { name: 'Guests in room SR-214' });
  };
  let list = await find();
  expect(within(list).getAllByRole('listitem')).toHaveLength(3);
  expect(list).not.toHaveTextContent(/child|born|passport|\+49/i);
  fireEvent.click(within(list).getByRole('button', { name: 'Open the record of Anna Müller' }));
  expect(onOpen).toHaveBeenCalledWith(1);

  list = await find();
  fireEvent.click(within(list).getByRole('button', { name: 'Register Markus Müller' }));
  expect(onRegister).toHaveBeenCalledWith(expect.objectContaining({ name: 'Markus Müller', room: 'SR-214', ref: expect.any(String) }));
  expect(getPatients()).toHaveLength(before);
});

test('an empty or unknown room is explained', async () => {
  render(<RoomWalkIn onRegister={() => {}} onOpen={() => {}} />);
  fireEvent.change(screen.getByLabelText('Room of the walk-in'), { target: { value: 'CB-108' } });
  fireEvent.click(screen.getByRole('button', { name: 'Find guests' }));
  expect(await screen.findByRole('alert')).toBeInTheDocument();
});
