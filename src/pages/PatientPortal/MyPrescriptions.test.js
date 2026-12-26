import { render, screen, waitFor } from '@testing-library/react';
import { PRESCRIPTION_TEXT, useMyPrescriptions } from './MyPrescriptions';
import fakeBackend from '../../utils/fakeBackend';

test('every portal language has every text', () => {
  const keys = Object.keys(PRESCRIPTION_TEXT.en);
  expect(Object.keys(PRESCRIPTION_TEXT).sort()).toEqual(['ar', 'de', 'en', 'it', 'pl', 'ru']);
  Object.values(PRESCRIPTION_TEXT).forEach((t) => expect(Object.keys(t)).toEqual(keys));
});

function Probe({ readable }) {
  const [list] = useMyPrescriptions(1, readable);
  return <p data-testid="count">{list.length}</p>;
}

test('prescriptions are asked for only after the PIN opened the record', async () => {
  const api = fakeBackend({ 'GET /api/patients/me/prescriptions': [{ id: 4, number: 'RX-1', revision: 1, replaced: false, doctorName: 'Dr. Test', issuedAt: '2026-12-26T10:00:00', receivedAt: '2026-12-26T10:01:00', isNew: true }] });
  try {
    const { rerender } = render(<Probe readable={false} />);
    expect(api.calls).toHaveLength(0);
    rerender(<Probe readable />);
    await waitFor(() => expect(screen.getByTestId('count')).toHaveTextContent('1'));
    rerender(<Probe readable={false} />);
    await waitFor(() => expect(screen.getByTestId('count')).toHaveTextContent('0'));
  } finally {
    api.stop();
  }
});
