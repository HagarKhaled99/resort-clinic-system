import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import Login from '../pages/Login/Login';
import { LOGIN_TEXT } from '../pages/Login/loginText';
import { ANSWER_WITHIN_MS, apiFetch } from './api';
import { forgetServer, wakeServer } from './serverWake';

const json = (body, status = 200) => ({ ok: status < 400, status, text: async () => JSON.stringify(body) });
const pass = (ms) => act(async () => { jest.advanceTimersByTime(ms); });
const settle = () => act(async () => { for (let i = 0; i < 20; i += 1) await Promise.resolve(); });
const calls = (path) => global.fetch.mock.calls.filter(([url]) => url.endsWith(path)).length;

beforeEach(() => {
  jest.useFakeTimers();
  localStorage.clear();
  sessionStorage.clear();
  forgetServer();
  process.env.REACT_APP_API_URL = 'http://clinic';
});

afterEach(() => {
  jest.useRealTimers();
  delete process.env.REACT_APP_API_URL;
  delete global.fetch;
});

const openLogin = () => render(
  <MemoryRouter initialEntries={['/login']}>
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/dashboard" element={<p>Staff dashboard</p>} />
    </Routes>
  </MemoryRouter>
);

test('a sleeping server: woken by opening the page, the wait is explained, one sign-in goes through by itself', async () => {
  let awake;
  global.fetch = jest.fn((url) => (url.endsWith('/api/health')
    ? new Promise((resolve) => { awake = () => resolve(json({ status: 'UP' })); })
    : Promise.resolve(json({ token: 't', user: { username: 'doctor', role: 'doctor', name: 'Dr. Mena' } }))));
  openLogin();
  expect(calls('/api/health')).toBe(1); // before anybody signs in
  expect(screen.queryByRole('status')).not.toBeInTheDocument();
  await pass(4100);
  expect(screen.getByRole('status')).toHaveTextContent(LOGIN_TEXT.en.waking);

  fireEvent.click(screen.getByRole('button', { name: 'doctor' }));
  fireEvent.click(screen.getByRole('button', { name: 'Sign in as Doctor' }));
  await settle();
  expect(screen.getByRole('status')).toHaveTextContent(LOGIN_TEXT.en.wakingSignIn);
  expect(calls('/api/auth/login')).toBe(0);

  await act(async () => { awake(); });
  await settle();
  expect(screen.getByText('Staff dashboard')).toBeInTheDocument();
  expect(calls('/api/health')).toBe(1);
  expect(calls('/api/auth/login')).toBe(1);
});

test('it knocks again while the server is starting', async () => {
  global.fetch = jest.fn().mockRejectedValueOnce(new TypeError('no answer')).mockResolvedValueOnce(json({}, 503)).mockResolvedValue(json({}));
  let done;
  wakeServer().then((ok) => { done = ok; });
  await settle();
  await pass(3000);
  await settle();
  await pass(3000);
  await settle();
  expect(done).toBe(true);
  expect(global.fetch).toHaveBeenCalledTimes(3);
});

test('a dead server: the button opens again with a message', async () => {
  global.fetch = jest.fn().mockRejectedValue(new TypeError('no answer'));
  openLogin();
  fireEvent.click(screen.getByRole('button', { name: 'doctor' }));
  fireEvent.click(screen.getByRole('button', { name: 'Sign in as Doctor' }));
  for (let i = 0; i < 62; i += 1) { await pass(3000); await settle(); }
  expect(screen.getByRole('alert')).toHaveTextContent(LOGIN_TEXT.en.serverSilent);
  expect(screen.getByRole('button', { name: 'Sign in as Doctor' })).toBeEnabled();
});

test('no call waits forever', async () => {
  global.fetch = jest.fn((url, { signal }) => new Promise((resolve, reject) => {
    signal.addEventListener('abort', () => reject(new Error('aborted')));
  }));
  const answer = apiFetch('/api/encounters', { method: 'POST', body: {} }).catch((e) => e);
  await pass(ANSWER_WITHIN_MS);
  expect((await answer).message).toMatch(/did not answer in time/);
});

test('every language explains the wait', () => {
  Object.values(LOGIN_TEXT).forEach((t) => ['waking', 'wakingSignIn', 'serverSilent'].forEach((key) => expect(t[key]).toBeTruthy()));
});
