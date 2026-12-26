import { useState } from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import LocationPicker from './LocationPicker';
import EmergencyReportForm from './EmergencyReportForm';
import { LOCATION_TEXT } from './locationText';
import { getEmergencyAlerts } from '../../utils/emergencyStorage';

// jsdom draws no map: a stand-in with a button that "moves the pin" or fails
jest.mock('./LocationMap', () => function FakeMap({ latitude, longitude, onMove, onError }) {
  return (
    <div data-testid="map">
      {latitude},{longitude}
      <button type="button" onClick={() => onMove(27.2, 33.8)}>move pin</button>
      <button type="button" onClick={onError}>break map</button>
    </div>
  );
});

const device = (answer) => { Object.defineProperty(navigator, 'geolocation', { configurable: true, value: answer && { getCurrentPosition: jest.fn(answer) } }); };
const here = (ok) => ok({ coords: { latitude: 27.123456, longitude: 33.654321, accuracy: 18.4 } });
const Host = ({ onValue }) => {
  const [value, setValue] = useState(null);
  return <LocationPicker value={value} onChange={(v) => { setValue(v); onValue(v); }} />;
};
const click = (name) => fireEvent.click(screen.getByRole('button', { name }));

beforeEach(() => { localStorage.clear(); sessionStorage.clear(); });
afterEach(() => { device(undefined); delete global.fetch; });

test('the location is read only after a tap, shown on the map, corrected and confirmed', async () => {
  device(here);
  const onValue = jest.fn();
  render(<Host onValue={onValue} />);
  expect(navigator.geolocation.getCurrentPosition).not.toHaveBeenCalled();
  click(/Use my current location/);
  expect(await screen.findByTestId('map')).toHaveTextContent('27.123456,33.654321');
  expect(screen.getByText(/accurate to about 18 m/)).toBeInTheDocument();
  click('move pin');
  expect(onValue).toHaveBeenLastCalledWith(expect.objectContaining({ latitude: 27.2, longitude: 33.8, accuracy: null, locationSource: 'MAP', confirmed: false }));
  click('Confirm this location');
  expect(onValue).toHaveBeenLastCalledWith(expect.objectContaining({ latitude: 27.2, confirmed: true }));
  expect(screen.getByText(/Location confirmed/)).toBeInTheDocument();
});

test.each([
  ['permission denied', (ok, fail) => fail({ code: 1 }), LOCATION_TEXT.en.denied],
  ['no position', (ok, fail) => fail({ code: 3 }), LOCATION_TEXT.en.failed],
  ['no geolocation in the browser', undefined, LOCATION_TEXT.en.failed],
])('%s: an explanation, nothing is invented', async (_, answer, text) => {
  device(answer);
  const onValue = jest.fn();
  render(<Host onValue={onValue} />);
  click(/Use my current location/);
  expect(await screen.findByRole('alert')).toHaveTextContent(text);
  expect(onValue).not.toHaveBeenCalled();
});

test('the address is looked up only when asked, and only the position is sent', async () => {
  device(here);
  global.fetch = jest.fn().mockResolvedValue({ ok: true, json: async () => ({ display_name: 'Beach Road, Hurghada' }) });
  render(<Host onValue={() => {}} />);
  click(/Use my current location/);
  await screen.findByTestId('map');
  expect(global.fetch).not.toHaveBeenCalled();
  click('Find the address');
  expect(await screen.findByText(/Beach Road, Hurghada/)).toBeInTheDocument();
  expect(global.fetch.mock.calls[0][0]).toBe('https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=27.123456&lon=33.654321');
});

const sendReport = async () => {
  click(/send alert/i);
  await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent(/sent/i));
  return getEmergencyAlerts()[0];
};

test('the map is down: the written place is enough', async () => {
  device((ok, fail) => fail({ code: 1 }));
  render(<EmergencyReportForm reporter={{ name: 'Guest', role: 'guest' }} />);
  fireEvent.change(screen.getByLabelText('Emergency type'), { target: { value: 'Chest pain' } });
  click('Choose on the map');
  click('break map');
  expect(screen.getByRole('alert')).toHaveTextContent(LOCATION_TEXT.en.mapFailed);
  fireEvent.change(screen.getByLabelText('Location'), { target: { value: 'Main pool' } });
  expect(await sendReport()).toEqual(expect.objectContaining({ location: 'Main pool', latitude: null, locationSource: 'MANUAL' }));
});

test('a position alone is enough too; an unconfirmed one is marked for the doctor', async () => {
  device(here);
  render(<EmergencyReportForm reporter={{ name: 'Guest', role: 'guest' }} />);
  fireEvent.change(screen.getByLabelText('Emergency type'), { target: { value: 'Chest pain' } });
  click(/Use my current location/);
  await screen.findByTestId('map');
  const alert = await sendReport();
  expect(alert).toEqual(expect.objectContaining({ latitude: 27.123456, longitude: 33.654321, locationSource: 'DEVICE', location: 'Map position 27.12346, 33.65432' }));
  expect(alert.description).toMatch(/not confirmed by the reporter/);
});

test('every portal language has every text', () => {
  const keys = Object.keys(LOCATION_TEXT.en);
  expect(Object.keys(LOCATION_TEXT).sort()).toEqual(['ar', 'de', 'en', 'it', 'pl', 'ru']);
  Object.values(LOCATION_TEXT).forEach((t) => expect(Object.keys(t)).toEqual(keys));
});
