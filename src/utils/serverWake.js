// =============================================================
//  The free server (Render) falls asleep when nobody uses it and needs a minute or two to start again.
//  The login page wakes it as soon as it opens, so it is often ready before the user has typed the password.
// =============================================================
import { useEffect, useState } from 'react';
import { getApiUrl, isBackendEnabled } from './api';

const FRESH_MS = 60 * 1000;            // answered less than a minute ago: surely awake
const GIVE_UP_MS = 3 * 60 * 1000;      // longer than any normal start
const ONE_TRY_MS = 60 * 1000;
const PAUSE_MS = 3000;

let lastAnswer = 0;
let waking = null;

const pause = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });

async function answers() {
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), ONE_TRY_MS);
  try {
    return (await fetch(`${getApiUrl()}/api/health`, { signal: stop.signal })).ok;
  } catch {
    return false; // still starting, or no internet
  } finally {
    clearTimeout(timer);
  }
}

async function knock() {
  const end = Date.now() + GIVE_UP_MS;
  while (Date.now() < end) {
    if (await answers()) {
      lastAnswer = Date.now();
      return true;
    }
    await pause(PAUSE_MS);
  }
  return false;
}

/** true as soon as the server answers; false when it did not answer for three minutes. Several callers share one wait. */
export function wakeServer() {
  if (!isBackendEnabled() || Date.now() - lastAnswer < FRESH_MS) return Promise.resolve(true);
  if (!waking) waking = knock().finally(() => { waking = null; });
  return waking;
}

/** For the tests: forget that the server answered. */
export const forgetServer = () => { lastAnswer = 0; waking = null; };

/** true when `busy` has lasted longer than `ms`: time to tell the user why they are waiting. */
export function useSlow(busy, ms = 4000) {
  const [slow, setSlow] = useState(false);
  useEffect(() => {
    if (!busy) return undefined;
    const timer = setTimeout(() => setSlow(true), ms);
    return () => { clearTimeout(timer); setSlow(false); };
  }, [busy, ms]);
  return slow;
}
