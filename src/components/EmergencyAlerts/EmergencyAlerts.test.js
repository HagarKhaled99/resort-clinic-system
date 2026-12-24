import { fireEvent, render, screen } from '@testing-library/react';
import EmergencyAlerts from './EmergencyAlerts';
import * as push from '../../utils/push';

jest.mock('../../utils/push', () => ({
  pushStatus: jest.fn(), enablePush: jest.fn(), disablePush: jest.fn(), isIphone: jest.fn(() => false), isHomeScreenApp: jest.fn(() => false),
}));

test('the doctor turns the alerts on for this phone', async () => {
  push.pushStatus.mockResolvedValue('off');
  push.enablePush.mockResolvedValue({ ok: true, status: 'on' });
  render(<EmergencyAlerts />);
  fireEvent.click(await screen.findByRole('button', { name: 'Turn on' }));
  expect(await screen.findByText(/Emergency alerts on this phone: ON/)).toBeInTheDocument();
  expect(screen.getByText(/also when it is locked/)).toBeInTheDocument();
});

test('blocked notifications explain what to do', async () => {
  push.pushStatus.mockResolvedValue('blocked');
  render(<EmergencyAlerts />);
  expect(await screen.findByText(/Allow them in the phone settings/)).toBeInTheDocument();
  expect(screen.queryByRole('button')).not.toBeInTheDocument();
});

test('an iPhone outside the home screen is told to add it first', async () => {
  push.pushStatus.mockResolvedValue('unsupported');
  push.isIphone.mockReturnValue(true);
  render(<EmergencyAlerts />);
  expect(await screen.findByText(/Add to Home Screen/)).toBeInTheDocument();
});
