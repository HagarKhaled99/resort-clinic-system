import { useState } from 'react';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import ChipPicker from './ChipPicker';
import { keepOption, storedOptions } from '../../utils/clinicalOptions';

function Form({ start = [] }) {
  const [value, setValue] = useState(start);
  return <ChipPicker label="Main Complaints" options={['Fever', 'Cough']} value={value} onChange={setValue} category="MAIN_COMPLAINT" searchable />;
}

beforeEach(async () => {
  localStorage.clear();
  for (const word of ['Jellyfish sting', 'Ear ache', 'Sunburn']) await keepOption('MAIN_COMPLAINT', word);
});

test('the doctor\'s own values stay folded behind one button; the search finds them too', () => {
  render(<Form />);
  expect(screen.getByRole('button', { name: 'Fever' })).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Sunburn' })).not.toBeInTheDocument();
  fireEvent.change(screen.getByRole('searchbox'), { target: { value: 'sunb' } });
  fireEvent.click(screen.getByRole('button', { name: 'Sunburn' }));
  fireEvent.change(screen.getByRole('searchbox'), { target: { value: '' } });
  expect(screen.getByRole('button', { name: 'Sunburn' })).toHaveAttribute('aria-pressed', 'true'); // chosen: always visible
  expect(screen.getByRole('button', { name: 'Show added by me (2)' })).toBeInTheDocument();
  expect(screen.getAllByRole('button')[0]).toHaveTextContent('Sunburn'); // and first, not below the suggested ones
});

test('an added value can be taken off the list', async () => {
  window.confirm = jest.fn(() => true);
  render(<Form />);
  fireEvent.click(screen.getByRole('button', { name: 'Show added by me (3)' }));
  const mine = screen.getByRole('group', { name: 'Main Complaints – added by me' });
  fireEvent.click(within(mine).getByRole('button', { name: 'Take Ear ache off the list' }));
  await waitFor(() => expect(storedOptions('MAIN_COMPLAINT')).toEqual(['Jellyfish sting', 'Sunburn']));
  expect(await screen.findByRole('button', { name: 'Hide added by me (2)' })).toBeInTheDocument();
});
