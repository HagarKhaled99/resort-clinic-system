import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import PinRequests from './PinRequests';
import fakeBackend from '../../utils/fakeBackend';

let api;
afterEach(() => api.stop());

test('the nurse sees who forgot the PIN and has no e-mail, checks the ID and gives the code', async () => {
  let waiting = [{ patientId: 7, name: 'Erik Lind', room: 'SR-121', requestedAt: '2026-12-28T10:00:00' }];
  api = fakeBackend({
    'GET /api/pin-requests': () => waiting,
    'POST /api/patients/7/pin-code': () => { waiting = []; return { code: 'K7PX2MQA' }; },
  });
  window.confirm = jest.fn(() => true);
  render(<PinRequests />);
  expect(await screen.findByText('Erik Lind')).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Give PIN code' }));
  expect(await screen.findByText('K7PX2MQA')).toBeInTheDocument();
  expect(window.confirm).toHaveBeenCalledWith(expect.stringMatching(/passport/));
  await waitFor(() => expect(screen.queryByRole('button', { name: 'Give PIN code' })).not.toBeInTheDocument());
});

test('nobody waits: nothing is shown', async () => {
  api = fakeBackend({ 'GET /api/pin-requests': [] });
  const { container } = render(<PinRequests />);
  await waitFor(() => expect(api.calls.length).toBe(1));
  expect(container).toBeEmptyDOMElement();
});
