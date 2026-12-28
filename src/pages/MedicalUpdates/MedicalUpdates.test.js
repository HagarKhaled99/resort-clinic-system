import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import MedicalUpdates from './MedicalUpdates';
import fakeBackend from '../../utils/fakeBackend';

const view = {
  updates: [
    { id: 1, type: 'STUDY', title: 'Test study about heat illness', url: 'https://example.org/1', date: '2026-12-20', source: 'Test source', specialty: 'Emergency medicine' },
    { id: 2, type: 'CONFERENCE', title: 'Test congress', url: 'https://example.org/2', date: null, source: 'Other source', specialty: null },
  ],
  total: 2, specialties: ['Emergency medicine'], lastSuccess: '2026-12-26T08:00:00',
  sources: [{ key: 'a', name: 'Test source', state: 'OK', lastSuccess: '2026-12-26T08:00:00' }, { key: 'b', name: 'Other source', state: 'UNAVAILABLE', lastSuccess: null }],
};
let api;
afterEach(() => api?.stop());

test('title, source, date and a direct link; an unavailable source is named', async () => {
  api = fakeBackend({ 'GET /api/medical-updates': view });
  render(<MedicalUpdates />);
  expect(await screen.findByRole('link', { name: 'Test study about heat illness' })).toHaveAttribute('href', 'https://example.org/1');
  expect(screen.getByText('20 Dec 2026 · Test source · Emergency medicine')).toBeInTheDocument();
  expect(screen.getByText('No date given · Other source')).toBeInTheDocument();
  expect(screen.getByRole('status')).toHaveTextContent(/Last successful update: 26 Dec 2026.*Not available at the moment: Other source \(last loaded: never\)/);
  expect(screen.queryByRole('option', { name: /workshops/ })).not.toBeInTheDocument();
  expect(screen.getByText(/never change the decision-support rules/)).toBeInTheDocument();
});

test('search and filters go to the server', async () => {
  api = fakeBackend({ 'GET /api/medical-updates': (_, path) => (path.includes('q=heat') ? { ...view, updates: [], total: 0 } : view) });
  render(<MedicalUpdates />);
  await screen.findByRole('link', { name: 'Test congress' });
  fireEvent.change(screen.getByLabelText('Topic'), { target: { value: 'heat' } });
  fireEvent.change(screen.getByLabelText('Content'), { target: { value: 'STUDY' } });
  expect(await screen.findByText('Nothing matches this search.')).toBeInTheDocument();
  await waitFor(() => expect(api.calls.at(-1).path).toBe('/api/medical-updates?q=heat&type=STUDY'));
});

test('a server error is shown, nothing is invented; without a server the page says so', async () => {
  api = fakeBackend({ 'GET /api/medical-updates': { status: 503, message: 'Service unavailable' } });
  const { unmount } = render(<MedicalUpdates />);
  expect(await screen.findByRole('alert')).toHaveTextContent('Service unavailable');
  expect(screen.queryByRole('list')).not.toBeInTheDocument();
  unmount();
  api.stop();
  render(<MedicalUpdates />);
  expect(screen.getByText(/needs the clinic server/)).toBeInTheDocument();
});
